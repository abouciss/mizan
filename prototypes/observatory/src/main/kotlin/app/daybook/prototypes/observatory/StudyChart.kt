package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.StudyWeek
import app.daybook.prototypes.isoWeek
import app.daybook.prototypes.minutesText

/**
 * Logged study per week, plotted as observations: a point per week with its value, a
 * dropline to the axis, the mean of the completed weeks as a dashed reference, and the
 * current week drawn open because it is still being recorded.
 */
@Composable
fun StudyChart(weeks: List<StudyWeek>, currentWeekStart: kotlinx.datetime.LocalDate, ink: Color, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    var hover by remember { mutableStateOf<Int?>(null) }
    val n = weeks.size
    Canvas(
        modifier.pointerInput(n) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    val p = e.changes.firstOrNull()?.position ?: continue
                    if (e.type == PointerEventType.Exit) { hover = null; continue }
                    val left = 52f; val right = 96f
                    val step = (size.width - left - right) / maxOf(n - 1, 1)
                    val i = ((p.x - left) / step + 0.5f).toInt()
                    hover = if (i in 0 until n && p.x > left - 20) i else null
                }
            }
        },
    ) {
        if (n == 0) return@Canvas
        val left = 52f; val right = 96f; val top = 22f; val bottom = 40f
        val w = size.width - left - right
        val h = size.height - top - bottom
        val max = weeks.maxOf { it.minutes }
        val ceil = ((max + 59) / 60 + 1) * 60
        fun x(i: Int) = left + i * w / maxOf(n - 1, 1)
        fun y(m: Int) = top + h - m / ceil.toFloat() * h
        // horizontal reference lines every hour, labelled
        var m = 0
        while (m <= ceil) {
            val yy = y(m)
            drawLine(if (m == 0) Obs.RuleStrong else Obs.Grid, Offset(left - 6f, yy), Offset(left + w + 18f, yy), 1f)
            val lab = measurer.measure(if (m == 0) "0" else "${m / 60}h", Type.mono(10.sp, Obs.Ink3))
            drawText(lab, topLeft = Offset(left - 12f - lab.size.width, yy - lab.size.height / 2f))
            // half-hour minor ticks on the axis
            if (m < ceil) drawLine(Obs.Ink4, Offset(left - 4f, y(m + 30)), Offset(left, y(m + 30)), 1f)
            m += 60
        }
        drawLine(Obs.RuleStrong, Offset(left, top - 6f), Offset(left, top + h), 1f)
        // mean of completed weeks
        val complete = weeks.filter { it.weekStart != currentWeekStart }
        if (complete.isNotEmpty()) {
            val mean = complete.sumOf { it.minutes } / complete.size
            val my = y(mean)
            drawLine(Obs.Ink3, Offset(left, my), Offset(left + w + 18f, my), 1f, pathEffect = Dashed)
            val lab = measurer.measure("mean ${minutesText(mean)}", Type.mono(9.5.sp, Obs.Ink3))
            drawText(lab, topLeft = Offset(left + w + 22f, my - lab.size.height / 2f))
        }
        // series
        val path = Path()
        weeks.forEachIndexed { i, wk ->
            val p = Offset(x(i), y(wk.minutes))
            if (i == 0) path.moveTo(p.x, p.y) else if (wk.weekStart != currentWeekStart) path.lineTo(p.x, p.y)
        }
        drawPath(path, ink, style = Stroke(1.4f))
        weeks.forEachIndexed { i, wk ->
            val current = wk.weekStart == currentWeekStart
            val p = Offset(x(i), y(wk.minutes))
            drawLine(if (hover == i) Obs.Ink3 else Obs.Grid, Offset(p.x, p.y + 5f), Offset(p.x, top + h), 1f)
            if (current && i > 0) drawLine(ink, Offset(x(i - 1), y(weeks[i - 1].minutes)), p, 1.2f, pathEffect = Dashed)
            if (current) {
                drawCircle(Obs.Navy, 5f, p); drawCircle(ink, 4.5f, p, style = Stroke(1.4f))
            } else drawCircle(ink, 3.6f, p)
            if (hover == i) drawReticleAt(p, Obs.Ink)
            val v = measurer.measure(minutesText(wk.minutes), Type.mono(10.sp, if (hover == i || current) Obs.Ink else Obs.Ink2))
            val prev = weeks.getOrNull(i - 1)?.minutes; val next = weeks.getOrNull(i + 1)?.minutes
            val ref = listOfNotNull(prev, next).let { if (it.isEmpty()) wk.minutes else it.sum() / it.size }
            val below = wk.minutes < ref
            drawText(v, topLeft = Offset(if (i == 0) p.x + 6f else p.x - v.size.width / 2f, if (below) p.y + 9f else p.y - 9f - v.size.height))
            // x labels: ISO week and the Monday's date
            val wl = measurer.measure("W${wk.weekStart.isoWeek()}", Type.mono(10.sp, if (current) Obs.Ink else Obs.Ink2, medium = current))
            drawText(wl, topLeft = Offset(p.x - wl.size.width / 2f, top + h + 8f))
            val dl = measurer.measure(if (current) "this week" else wk.weekStart.dm(), Type.mono(9.sp, if (current) Obs.Signal else Obs.Ink4))
            drawText(dl, topLeft = Offset(p.x - dl.size.width / 2f, top + h + 8f + wl.size.height))
            drawLine(Obs.Ink3, Offset(p.x, top + h), Offset(p.x, top + h + 4f), 1f)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawReticleAt(p: Offset, color: Color) {
    val r = 9f; val a = 4f
    for ((sx, sy) in listOf(-1f to -1f, 1f to -1f, -1f to 1f, 1f to 1f)) {
        val cx = p.x + sx * r; val cy = p.y + sy * r
        drawLine(color, Offset(cx, cy), Offset(cx - sx * a, cy), 1f)
        drawLine(color, Offset(cx, cy), Offset(cx, cy - sy * a), 1f)
    }
}
