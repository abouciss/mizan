package app.daybook.prototypes.swiss

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.PrototypeFonts

/* ---------------------------------------------------------------------------------
 * Tokens. Monochrome (paper, ink, three greys) plus one signal colour.
 * Signal yellow is used only as a FIELD behind black type ("now", "next", overdue),
 * never as a line or as type on white, where it would not read.
 * ------------------------------------------------------------------------------- */
object Sw {
    val Paper = Color(0xFFFFFFFF)
    val Ink = Color(0xFF0B0B0B)
    val Grey1 = Color(0xFF555555)   // secondary type
    val Grey2 = Color(0xFF999999)   // tertiary type, past rows
    val Rule = Color(0xFFD4D4D4)    // hairlines
    val Fill = Color(0xFFEBEBEB)    // class blocks, hover on fields
    val Hover = Color(0xFFF3F3F3)   // row hover
    val Guide = Color(0xFFFAFAFA)   // column guides
    val Signal = Color(0xFFFFD100)  // signal yellow
}

/* Type: Archivo for everything. Sizes are px at density 1 (renders are 1:1). */
object Ty {
    private val f = PrototypeFonts.Archivo
    private val trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

    fun s(size: Int, weight: FontWeight = FontWeight.Normal, tnum: Boolean = false, track: Float = 0f, line: Float = 1.3f) = TextStyle(
        fontFamily = f, fontSize = size.sp, fontWeight = weight, color = Sw.Ink,
        lineHeight = (size * line).sp, letterSpacing = track.sp,
        fontFeatureSettings = if (tnum) "tnum" else null,
    )

    /** Large figures: line box trimmed to the glyphs so they sit exactly on the grid. */
    fun fig(size: Int, weight: FontWeight = FontWeight.ExtraBold) = TextStyle(
        fontFamily = f, fontSize = size.sp, fontWeight = weight, color = Sw.Ink,
        lineHeight = size.sp, lineHeightStyle = trim, letterSpacing = (-size * 0.035f).sp,
        fontFeatureSettings = "tnum",
    )

    val Label = s(11, FontWeight.Medium, track = 0.2f)          // column heads, captions
    val LabelB = s(11, FontWeight.SemiBold, track = 0.2f)
    val Small = s(12)
    val SmallM = s(12, FontWeight.Medium)
    val Body = s(14)
    val BodyM = s(14, FontWeight.Medium)
    val BodyB = s(14, FontWeight.SemiBold)
    val Lead = s(17, FontWeight.SemiBold)
    val Title = s(22, FontWeight.SemiBold, track = -0.3f, line = 1.15f)
    val Time = s(19, FontWeight.SemiBold, tnum = true)
    val TimeS = s(12, FontWeight.Medium, tnum = true)
    val Num = s(14, FontWeight.Medium, tnum = true)
}

/** Single-line (by default) text that ellipsises deliberately rather than clipping. */
@Composable
fun T(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Sw.Ink,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
    strike: Boolean = false,
) = BasicText(
    text = text,
    modifier = modifier,
    style = style.copy(color = color, textAlign = align, textDecoration = if (strike) TextDecoration.LineThrough else null),
    overflow = TextOverflow.Ellipsis,
    maxLines = maxLines,
    softWrap = true,
)

/* ---------------------------------------------------------------------------------
 * The grid: 12 columns, fixed margins and gutters, recomputed for the window width.
 * Every block is placed by column index and span, never by free x coordinates.
 * ------------------------------------------------------------------------------- */
class Grid(val width: Dp, val height: Dp) {
    val wide = width >= 1300.dp
    val margin: Dp = if (wide) 32.dp else 24.dp
    val gutter: Dp = if (wide) 16.dp else 12.dp
    val col: Dp = (width - margin * 2 - gutter * 11) / 12
    /** Baseline unit for vertical rhythm. */
    val unit: Dp = if (wide) 8.dp else 7.dp

    fun span(n: Int): Dp = col * n + gutter * (n - 1)
    /** x of the left edge of column [c] (0-based) from the window edge. */
    fun x(c: Int): Dp = margin + (col + gutter) * c
}

val LocalGrid = staticCompositionLocalOf<Grid> { error("no grid") }
