package es.soutullo.blitter.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import es.soutullo.blitter.app.Theme
import es.soutullo.blitter.res.Res
import es.soutullo.blitter.res.caveat_700
import es.soutullo.blitter.res.fake_receipt
import es.soutullo.blitter.res.red_hat_text_400
import es.soutullo.blitter.res.red_hat_text_500
import es.soutullo.blitter.res.red_hat_text_600
import es.soutullo.blitter.res.red_hat_text_700
import org.jetbrains.compose.resources.Font

@Immutable
class Colors(
    val paper: Color, val ink: Color, val faded: Color,
    /** What the user writes and what can be tapped. */
    val pen: Color,
    /** Filled buttons, always with white text. */
    val button: Color,
    val buttonOff: Color, val buttonOffText: Color,
    val desk: Color, val ticket: Color, val sheet: Color,
    val editing: Color, val hint: Color,
    val dash: Color, val lightDash: Color, val hairline: Color, val box: Color, val used: Color,
    val bar: Color, val scrim: Color,
    /** What does not add up: its text and what is behind it. */
    val warn: Color, val warnBack: Color,
    val dark: Boolean,
)

val Light = Colors(
    paper = Color.White, ink = Color(0xFF111111), faded = Color(0xFF5F5F5F),
    pen = Color(0xFF1B46C9), button = Color(0xFF1B46C9), buttonOff = Color(0xFFE4E6EA), buttonOffText = Color(0xFF5F5F5F),
    desk = Color(0xFFF2F3F5), ticket = Color.White, sheet = Color.White,
    editing = Color(0xFFF2F5FF), hint = Color(0xFF767676),
    dash = Color(0xFF111111), lightDash = Color(0xFF9B9B9B), hairline = Color(0xFFE9EAEC), box = Color(0xFF9A9A9A), used = Color(0xFFB3B3B3),
    bar = Color(0xFF1B1B1F), scrim = Color(0x77000000), warn = Color(0xFF923600), warnBack = Color(0xFFFFF1DF), dark = false,
)

val Dark = Colors(
    paper = Color(0xFF17181B), ink = Color(0xFFECEBE7), faded = Color(0xFFA6A8AD),
    pen = Color(0xFF9DB8FF), button = Color(0xFF3560E6), buttonOff = Color(0xFF2B2E34), buttonOffText = Color(0xFFA6A8AD),
    desk = Color(0xFF0E0F11), ticket = Color(0xFF26282D), sheet = Color(0xFF222428),
    editing = Color(0xFF202A42), hint = Color(0xFF92959B),
    dash = Color(0xFF85878D), lightDash = Color(0xFF63666C), hairline = Color(0xFF2E3036), box = Color(0xFF8B8D93), used = Color(0xFF63666C),
    bar = Color(0xFF3A3D44), scrim = Color(0xAA000000), warn = Color(0xFFFFCC90), warnBack = Color(0xFF38291F), dark = true,
)

/** The three letters: what is printed, what is written by hand and what belongs to the app. */
@Immutable
class Letters(val receipt: FontFamily, val hand: FontFamily, val app: FontFamily)

val LocalColors = staticCompositionLocalOf { Light }
val LocalLetters = staticCompositionLocalOf<Letters> { error("No letters") }
val LocalStill = staticCompositionLocalOf { false }

val colors @Composable get() = LocalColors.current

@Composable
fun BlitterTheme(theme: Theme, still: Boolean, content: @Composable () -> Unit) {
    val dark = when (theme) { Theme.SYSTEM -> isSystemInDarkTheme(); Theme.LIGHT -> false; Theme.DARK -> true }
    val receipt = FontFamily(Font(Res.font.fake_receipt))
    val hand = FontFamily(Font(Res.font.caveat_700, FontWeight.Bold))
    val app = FontFamily(
        Font(Res.font.red_hat_text_400, FontWeight.Normal), Font(Res.font.red_hat_text_500, FontWeight.Medium),
        Font(Res.font.red_hat_text_600, FontWeight.SemiBold), Font(Res.font.red_hat_text_700, FontWeight.Bold),
    )
    CompositionLocalProvider(
        LocalColors provides if (dark) Dark else Light,
        LocalLetters provides remember(receipt, hand, app) { Letters(receipt, hand, app) },
        LocalStill provides still,
        content = content,
    )
}

private val Centered = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

fun Letters.printed(size: Float, color: Color, bold: Boolean = false, line: Float = size * 1.3f) = TextStyle(
    color = color, fontFamily = receipt, fontSize = size.sp, lineHeight = line.sp, lineHeightStyle = Centered,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, letterSpacing = (-0.045).em,
)

fun Letters.written(size: Float, color: Color, line: Float = size * 1.15f) = TextStyle(
    color = color, fontFamily = hand, fontSize = size.sp, lineHeight = line.sp, lineHeightStyle = Centered, fontWeight = FontWeight.Bold,
)

fun Letters.plain(size: Float, color: Color, weight: FontWeight = FontWeight.Normal, line: Float = size * 1.3f) = TextStyle(
    color = color, fontFamily = app, fontSize = size.sp, lineHeight = line.sp, lineHeightStyle = Centered, fontWeight = weight,
)

/** Printed on the receipt. */
@Composable
fun Printed(
    text: String, modifier: Modifier = Modifier, size: Float = 15f, color: Color = colors.ink, bold: Boolean = false,
    align: TextAlign = TextAlign.Unspecified, lines: Int = Int.MAX_VALUE,
) = BasicText(
    text, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis,
    style = LocalLetters.current.printed(size, color, bold).copy(textAlign = align),
)

/** Written by hand. */
@Composable
fun Written(text: String, modifier: Modifier = Modifier, size: Float = 24f, color: Color = colors.pen, align: TextAlign = TextAlign.Unspecified, lines: Int = 1) =
    BasicText(text, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis, style = LocalLetters.current.written(size, color).copy(textAlign = align))

/** Said by the app. */
@Composable
fun Say(
    text: String, modifier: Modifier = Modifier, size: Float = 15.5f, color: Color = colors.ink, weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Unspecified, lines: Int = Int.MAX_VALUE,
) = BasicText(text, modifier, maxLines = lines, overflow = TextOverflow.Ellipsis, style = LocalLetters.current.plain(size, color, weight).copy(textAlign = align))
