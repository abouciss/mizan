package app.daybook.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Text in the Daybook type system. Single line and ellipsised unless told otherwise. */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Daybook.type.body,
    color: Color = Color.Unspecified,
    maxLines: Int = 1,
) {
    val resolved = when {
        color.isSpecified -> color
        style.color.isSpecified -> style.color
        else -> LocalContentColor.current
    }
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = resolved),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** 1px horizontal separator. The default way to divide content: no cards, no boxes. */
@Composable
fun Hairline(modifier: Modifier = Modifier, color: Color = Daybook.colors.separator) {
    Box(modifier.fillMaxWidth().height(Stroke.hairline).background(color))
}

@Composable
fun VerticalHairline(modifier: Modifier = Modifier, color: Color = Daybook.colors.separator) {
    Box(modifier.fillMaxHeight().width(Stroke.hairline).background(color))
}

/**
 * The few glyphs the app needs, each carrying meaning (state, disclosure, repetition);
 * drawn, so no icon library is required.
 */
enum class Glyph { Check, ChevronLeft, ChevronRight, ChevronDown, Repeat }

@Composable
fun GlyphIcon(glyph: Glyph, color: Color, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            when (glyph) {
                Glyph.Check -> {
                    moveTo(w * 0.18f, h * 0.52f)
                    lineTo(w * 0.42f, h * 0.76f)
                    lineTo(w * 0.84f, h * 0.26f)
                }
                Glyph.ChevronLeft -> {
                    moveTo(w * 0.64f, h * 0.2f)
                    lineTo(w * 0.32f, h * 0.5f)
                    lineTo(w * 0.64f, h * 0.8f)
                }
                Glyph.ChevronRight -> {
                    moveTo(w * 0.36f, h * 0.2f)
                    lineTo(w * 0.68f, h * 0.5f)
                    lineTo(w * 0.36f, h * 0.8f)
                }
                Glyph.ChevronDown -> {
                    moveTo(w * 0.2f, h * 0.36f)
                    lineTo(w * 0.5f, h * 0.68f)
                    lineTo(w * 0.8f, h * 0.36f)
                }
                Glyph.Repeat -> {
                    // An open circle with an arrowhead at its end.
                    arcTo(Rect(w * 0.14f, h * 0.14f, w * 0.86f, h * 0.86f), -60f, 300f, forceMoveTo = true)
                    moveTo(w * 0.72f, h * 0.06f)
                    lineTo(w * 0.70f, h * 0.24f)
                    lineTo(w * 0.88f, h * 0.30f)
                }
            }
        }
        drawPath(path, color, style = DrawStroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
