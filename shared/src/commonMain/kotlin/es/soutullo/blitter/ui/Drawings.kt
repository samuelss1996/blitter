package es.soutullo.blitter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private fun path(data: String) = PathParser().parsePathString(data).toPath()
private fun circle(x: Float, y: Float, r: Float) = "M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0"

/** Icons drawn on a 24 × 24 grid with a thin line. */
enum class Icon(data: String, val filled: Boolean = false) {
    CAMERA("M3 8.5h4L8.8 5.5h6.4L17 8.5h4V19H3z" + circle(12f, 13.3f, 3.6f)),
    GALLERY("M3.5 5h17v14h-17zM4 17l5-5.5 4 4 2.5-2.5 4.500 4.500" + circle(15.8f, 9f, 1.3f)),
    PENCIL("M4.500 19.500l1-4L16.700 4.300l3 3L8.500 18.500zM14.500 6.500l3 3"),
    SEARCH(circle(10.5f, 10.5f, 6f) + "M15 15l5 5"),
    SETTINGS("M4 7.500h9M17.500 7.500H20M4 16.500h3M11.500 16.500H20" + circle(15.2f, 7.5f, 2.2f) + circle(9.2f, 16.5f, 2.2f)),
    LIGHT("M13 3L6 13.500h5L10 21l8-11h-5.500z"),
    CLOSE("M6 6l12 12M18 6L6 18"),
    BACK("M20 12H4.500M10.500 6L4.500 12l6 6"),
    ADD_PERSON(circle(9.5f, 8f, 3.7f) + "M2.8 20c.3-4 3-6.300 6.700-6.300s6.400 2.300 6.700 6.300M19 6.500v6M16 9.500h6"),
    MORE(circle(12f, 5.5f, 1.8f) + circle(12f, 12f, 1.8f) + circle(12f, 18.5f, 1.8f), filled = true),
    DOWN("M7 10l5 5 5-5"),
    UP("M7 14.500l5-5 5 5"),
    PLUS("M12 6v12M6 12h12"),
    MINUS("M6 12h12"),
    SCISSORS(circle(5.5f, 7f, 2.4f) + circle(5.5f, 17f, 2.4f) + "M7.500 8.500L20 17M7.500 15.500L20 7"),
    ;

    val path by lazy { path(data) }
}

@Composable
fun Drawing(icon: Icon, modifier: Modifier = Modifier, size: Dp = 24.dp, color: Color = colors.ink, label: String? = null, width: Dp = 1.8.dp) {
    Canvas(modifier.size(size).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)) {
        val scale = this.size.minDimension / 24f
        val p = Path().apply { addPath(icon.path); transform(Matrix().apply { scale(scale, scale) }) }
        if (icon.filled) drawPath(p, color) else drawPath(p, color, style = Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private val rings = listOf(
    "M58 3C30 0 3 7 3 21c0 13 26 17 50 16 26-1 44-7 44-19C97 6 70 1 40 5",
    "M30 5C60-1 97 5 97 20 97 33 66 38 42 37 18 36 2 30 3 18 4 8 30 2 66 4",
    "M70 5C45 0 5 3 3 19 2 33 30 38 55 37 82 36 98 29 97 17 96 7 75 3 52 3",
).map { path(it) }
private val corners = path("M2 15C1.500 10 2 6 2.500 2.500 8 1.500 13 2 18 2M82 2.500c5-.8 11-.6 15.500-.3.6 4 .4 9 .3 13M98 85c.3 5 .2 9-.3 12.700-5 .5-10 .4-15 .1M18 98c-6 .2-11 .1-15.700-.4C1.800 93 2 89 2.200 85")
private val tick = path("M2 13c3 2 4 4 6 8C11 13 15 7 23 1")

private fun DrawScope.stretched(path: Path, width: Float, height: Float, area: Rect, color: Color, stroke: Dp, part: Float = 1f) {
    val p = Path().apply {
        addPath(path)
        transform(Matrix().apply { translate(area.left, area.top); scale(area.width / width, area.height / height) })
    }
    val drawn = if (part >= 1f) p else Path().also { out -> PathMeasure().apply { setPath(p, false) }.let { it.getSegment(0f, it.length * part, out) } }
    drawPath(drawn, color, style = Stroke(stroke.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** A circle by hand around something, drawn out of its bounds. */
fun Modifier.circled(color: Color, kind: Int = 0, x: Dp = 6.dp, y: Dp = 6.dp, stroke: Dp = 2.4.dp, part: () -> Float = { 1f }) = drawWithContent {
    drawContent()
    if (part() > 0) stretched(rings[kind.mod(rings.size)], 100f, 40f, Rect(-x.toPx(), -y.toPx(), size.width + x.toPx(), size.height + y.toPx()), color, stroke, part())
}

/** Four corners by hand. */
fun Modifier.framed(color: Color, stroke: Dp = 3.dp) = drawWithContent {
    drawContent()
    stretched(corners, 100f, 100f, Rect(Offset.Zero, size), color, stroke)
}

@Composable
fun Tick(modifier: Modifier = Modifier, color: Color = colors.pen) =
    Canvas(modifier.size(26.dp)) { stretched(tick, 24f, 24f, Rect(Offset.Zero, size), color, 3.dp) }

fun Modifier.dashedLine(color: Color, top: Boolean = false, width: Dp = 1.5.dp) = drawBehind {
    val y = if (top) width.toPx() / 2 else size.height - width.toPx() / 2
    dashes(color, y, width.toPx())
}

fun DrawScope.dashes(color: Color, y: Float, width: Float, from: Float = 0f, to: Float = size.width) {
    val dash = width * 3
    // One by one: before Android 9, path effects are ignored in lines.
    val points = mutableListOf<Offset>()
    var x = from
    while (x < to) { points += Offset(x, y); points += Offset((x + dash).coerceAtMost(to), y); x += dash * 1.8f }
    drawPoints(points, PointMode.Lines, color, width)
}

fun Modifier.solidLine(color: Color, width: Dp = 1.5.dp) = drawBehind {
    val y = size.height - width.toPx() / 2
    drawLine(color, Offset(0f, y), Offset(size.width, y), width.toPx())
}

/** Something that may have been read wrong. */
fun Modifier.doubtful(color: Color, width: Float, end: Boolean) = drawBehind {
    val step = 3.dp.toPx()
    val y = size.height - 5.dp.toPx()
    val long = width.coerceAtMost(size.width)
    var x = if (end) size.width - long else 0f
    val wave = Path().apply {
        moveTo(x, y)
        var up = true
        while (x < (if (end) size.width else long)) { quadraticTo(x + step / 2, if (up) y - step else y + step, x + step, y); x += step; up = !up }
    }
    drawPath(wave, color, style = Stroke(1.5.dp.toPx()))
}

/** Paper cut with teeth at the bottom. */
object TornPaper : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val tooth = with(density) { 6.dp.toPx() }
        val count = (size.width / with(density) { 7.5.dp.toPx() }).toInt().coerceAtLeast(2) / 2 * 2
        return Outline.Generic(Path().apply {
            moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height - tooth)
            for (i in count - 1 downTo 0) lineTo(size.width * i / count, if (i % 2 == 1) size.height else size.height - tooth)
            close()
        })
    }
}
