package app.daybook.prototypes.observatory

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Course
import app.daybook.prototypes.PrototypeFonts

/** Modern Observatory tokens: midnight navy plate, silver inks, one sodium-lamp signal. */
object Obs {
    /** The plate: midnight navy. */
    val Navy = Color(0xFF0E1627)
    /** The instrument strip and selected rows: one step darker. */
    val NavyDeep = Color(0xFF0A111F)
    /** Hover and selection wash. */
    val NavyLift = Color(0xFF142036)

    /** Coordinate grid hairlines. */
    val Grid = Color(0xFF1B2740)
    /** Rules, outlines and axes. */
    val Rule = Color(0xFF2B3A57)
    val RuleStrong = Color(0xFF41526F)

    /** Silver inks, from primary text down to tick marks. */
    val Ink = Color(0xFFDDE4EE)
    val Ink2 = Color(0xFFA7B3C6)
    val Ink3 = Color(0xFF7A89A2)
    val Ink4 = Color(0xFF52617B)

    /** Sodium-lamp amber: "now" and urgency only. */
    val Signal = Color(0xFFE6A65D)

    /** Course inks: desaturated, like coloured inks on a star chart. */
    val CourseInks = listOf(
        Color(0xFF86A9D0), // 0 cobalt
        Color(0xFFB09CD6), // 1 heliotrope
        Color(0xFF80B9A3), // 2 verdigris
        Color(0xFFCE939C), // 3 madder
    )

    fun ink(course: Course?): Color = course?.let { CourseInks[it.colorIndex % CourseInks.size] } ?: Ink2
}

/** Type system: Jost for language, Plex Mono for measurements. */
object Type {
    private val jost = PrototypeFonts.Jost
    private val mono = PrototypeFonts.PlexMono

    val Display = TextStyle(fontFamily = jost, fontWeight = FontWeight.Light, fontSize = 34.sp, lineHeight = 40.sp, color = Obs.Ink, letterSpacing = (-0.3).sp)
    val Title = TextStyle(fontFamily = jost, fontWeight = FontWeight.Light, fontSize = 27.sp, lineHeight = 32.sp, color = Obs.Ink, letterSpacing = (-0.2).sp)
    val Heading = TextStyle(fontFamily = jost, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 22.sp, color = Obs.Ink)
    val Body = TextStyle(fontFamily = jost, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 19.sp, color = Obs.Ink)
    val BodyLight = TextStyle(fontFamily = jost, fontWeight = FontWeight.Light, fontSize = 14.sp, lineHeight = 21.sp, color = Obs.Ink2)
    val Small = TextStyle(fontFamily = jost, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 16.sp, color = Obs.Ink2)
    val Nav = TextStyle(fontFamily = jost, fontWeight = FontWeight.Normal, fontSize = 13.5.sp, lineHeight = 18.sp, color = Obs.Ink2, letterSpacing = 0.3.sp)

    /** Figures, times and coordinates. */
    fun mono(size: TextUnit = 11.sp, color: Color = Obs.Ink3, medium: Boolean = false, tracking: TextUnit = 0.2.sp) =
        TextStyle(fontFamily = mono, fontWeight = if (medium) FontWeight.Medium else FontWeight.Normal, fontSize = size, lineHeight = (size.value + 4).sp, color = color, letterSpacing = tracking)

    /** Legend labels: small capitals set in mono, tracked. */
    fun legend(color: Color = Obs.Ink3, size: TextUnit = 9.5.sp) = mono(size, color, medium = true, tracking = 1.3.sp)
}

/** Single-line text that ellipsises deliberately. */
@Composable
fun Txt(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color? = null,
    maxLines: Int = 1,
    align: TextAlign? = null,
) {
    var s = if (color != null) style.copy(color = color) else style
    if (align != null) s = s.copy(textAlign = align)
    BasicText(text, modifier, style = s, overflow = TextOverflow.Ellipsis, softWrap = maxLines > 1, maxLines = maxLines)
}

/** A legend label: always upper case. */
@Composable
fun Legend(text: String, modifier: Modifier = Modifier, color: Color = Obs.Ink3) =
    Txt(text.uppercase(), Type.legend(color), modifier)
