package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The symbol set. Every mark means one thing, everywhere:
 * Event ● filled circle (class, lab, section, office hours, appointment)
 * Study ○ open circle (a planned or logged study session)
 * Exam ▲ filled triangle
 * Deadline ◆ filled diamond (assignment due)
 * Task □ open square;  Done ■ filled square with a notch
 * Now ⊕ crosshair (the meridian)
 * Recurring: an open arc with a barb
 */
enum class Mark { Event, Study, Exam, Deadline, Task, Done, Now, Recurring }

@Composable
fun Glyph(mark: Mark, color: Color, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    Canvas(modifier.size(size)) { drawMark(mark, center, this.size.minDimension, color) }
}

fun DrawScope.drawMark(mark: Mark, c: Offset, s: Float, color: Color, stroke: Float = 1.2f) {
    val h = s / 2f
    when (mark) {
        Mark.Event -> drawCircle(color, h * 0.72f, c)
        Mark.Study -> drawCircle(color, h * 0.68f, c, style = Stroke(stroke))
        Mark.Exam -> {
            val p = Path().apply {
                moveTo(c.x, c.y - h * 0.85f); lineTo(c.x + h * 0.9f, c.y + h * 0.7f); lineTo(c.x - h * 0.9f, c.y + h * 0.7f); close()
            }
            drawPath(p, color)
        }
        Mark.Deadline -> {
            val r = h * 0.85f
            val p = Path().apply { moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close() }
            drawPath(p, color)
        }
        Mark.Task -> {
            val r = h * 0.68f
            drawRect(color, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(stroke))
        }
        Mark.Done -> {
            val r = h * 0.7f
            drawRect(color, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
            drawLine(Obs.Navy, Offset(c.x - r * 0.5f, c.y + r * 0.02f), Offset(c.x - r * 0.1f, c.y + r * 0.42f), 1.4f)
            drawLine(Obs.Navy, Offset(c.x - r * 0.1f, c.y + r * 0.42f), Offset(c.x + r * 0.55f, c.y - r * 0.45f), 1.4f)
        }
        Mark.Now -> {
            drawCircle(color, h * 0.5f, c, style = Stroke(stroke))
            drawLine(color, Offset(c.x - h, c.y), Offset(c.x - h * 0.25f, c.y), stroke)
            drawLine(color, Offset(c.x + h * 0.25f, c.y), Offset(c.x + h, c.y), stroke)
            drawLine(color, Offset(c.x, c.y - h), Offset(c.x, c.y - h * 0.25f), stroke)
            drawLine(color, Offset(c.x, c.y + h * 0.25f), Offset(c.x, c.y + h), stroke)
        }
        Mark.Recurring -> {
            val r = h * 0.62f
            drawArc(color, -60f, 290f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(stroke))
            // barb at the arc's start (angle -60°)
            val a = Math.toRadians(-60.0)
            val tip = Offset(c.x + r * kotlin.math.cos(a).toFloat(), c.y + r * kotlin.math.sin(a).toFloat())
            drawLine(color, tip, Offset(tip.x - h * 0.45f, tip.y - h * 0.05f), stroke)
            drawLine(color, tip, Offset(tip.x + h * 0.05f, tip.y - h * 0.45f), stroke)
        }
    }
}

/** Four corner brackets: the selection reticle. */
fun DrawScope.drawReticle(color: Color, inset: Float = 0f, arm: Float = 7f, stroke: Float = 1f) {
    val l = inset; val t = inset; val r = size.width - inset; val b = size.height - inset
    drawLine(color, Offset(l, t), Offset(l + arm, t), stroke); drawLine(color, Offset(l, t), Offset(l, t + arm), stroke)
    drawLine(color, Offset(r, t), Offset(r - arm, t), stroke); drawLine(color, Offset(r, t), Offset(r, t + arm), stroke)
    drawLine(color, Offset(l, b), Offset(l + arm, b), stroke); drawLine(color, Offset(l, b), Offset(l, b - arm), stroke)
    drawLine(color, Offset(r, b), Offset(r - arm, b), stroke); drawLine(color, Offset(r, b), Offset(r, b - arm), stroke)
}

/** Priority as a short stack of ticks: three for high, two for medium, one for low. */
fun DrawScope.drawPriority(level: Int, color: Color, faint: Color) {
    val w = size.width; val hgt = size.height
    for (i in 0 until 3) {
        val x = w - 1f - i * 4f
        drawLine(if (i < level) color else faint, Offset(x, hgt * 0.15f), Offset(x, hgt * 0.85f), 1.4f)
    }
}
