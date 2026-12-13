package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class ObsKind { Event, Study, Deadline, Task }

/** One thing plotted on today's dial and listed in the ephemeris. Every one is a real item. */
data class Observation(
    val id: String,
    val kind: ObsKind,
    val title: String,
    val short: String,
    val meta: String,
    val start: LocalTime,
    val end: LocalTime?,
    val ink: Color,
    val mark: Mark,
    val at: LocalDateTime,
)

/**
 * The day dial: a clock face from 08:00 to 20:00 (the hour hand's own positions), so
 * the meridian sits where a watch would point. Classes and appointments ride on a band
 * outside the scale, planned study on an open band inside it, deadlines sit on the scale.
 * The centre is a readout for whichever observation is in focus.
 */
private class DialGeo(w: Float, h: Float, compact: Boolean) {
    val s = minOf(w, h)
    val c = Offset(w / 2f, h / 2f)
    val margin = if (compact) 84f else 80f
    val rS = s / 2f - margin
    val rEvent = rS + 10f
    val eventW = 12f
    val rNum = rS - 21f
    val rStudy = rS - 42f
    val studyW = 11f
    val rInner = rStudy - 14f

    /** Clock angle in degrees from twelve o'clock, clockwise, for minutes of the day. */
    fun angle(min: Int): Float = ((min / 60f) % 12f) * 30f
    fun point(min: Int, r: Float): Offset {
        val a = Math.toRadians(angle(min).toDouble())
        return Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat())
    }
    fun minutesAt(p: Offset): Int {
        var a = Math.toDegrees(atan2((p.x - c.x).toDouble(), (c.y - p.y).toDouble()))
        if (a < 0) a += 360.0
        val h12 = a / 30.0
        val h = if (h12 >= 8) h12 else h12 + 12
        return (h * 60).toInt()
    }
}

const val DialStart = 8 * 60
const val DialEnd = 20 * 60

@Composable
fun DayDial(
    data: SampleData,
    items: List<Observation>,
    focus: String?,
    onHover: (String?) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    val hover by rememberUpdatedState(onHover)
    val now = data.now.time.mod
    Canvas(
        modifier.pointerInput(items, compact) {
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent()
                    val p = e.changes.firstOrNull()?.position ?: continue
                    if (e.type == PointerEventType.Exit) { hover(null); continue }
                    val g = DialGeo(size.width.toFloat(), size.height.toFloat(), compact)
                    val r = hypot(p.x - g.c.x, p.y - g.c.y)
                    val m = g.minutesAt(p)
                    val hit = when {
                        r in (g.rS - 8f)..(g.rS + 6f) ->
                            items.firstOrNull { (it.kind == ObsKind.Deadline || it.kind == ObsKind.Task) && kotlin.math.abs(it.start.mod - m) <= 8 }
                                ?: items.firstOrNull { it.kind == ObsKind.Event && m in it.start.mod..(it.end?.mod ?: it.start.mod) }
                        r in (g.rEvent - 10f)..(g.rEvent + 12f) ->
                            items.firstOrNull { it.kind == ObsKind.Event && m in it.start.mod..(it.end?.mod ?: it.start.mod) }
                        r in (g.rStudy - 10f)..(g.rStudy + 10f) ->
                            items.firstOrNull { it.kind == ObsKind.Study && m in it.start.mod..(it.end?.mod ?: it.start.mod) }
                        else -> null
                    }
                    hover(hit?.id)
                }
            }
        },
    ) {
        val g = DialGeo(size.width, size.height, compact)
        drawScale(g, now, measurer)
        val focused = items.firstOrNull { it.id == focus }

        // planned study: open bands inside the scale
        items.filter { it.kind == ObsKind.Study }.forEach { o ->
            val past = (o.end?.mod ?: o.start.mod) <= now
            val ink = if (past) o.ink.copy(alpha = 0.4f) else o.ink
            bandOutline(g, o.start.mod, o.end!!.mod, g.rStudy, g.studyW, ink, o.id == focus)
        }
        // events: solid bands outside the scale, with short labels on leaders
        items.filter { it.kind == ObsKind.Event }.forEach { o ->
            val past = (o.end?.mod ?: o.start.mod) <= now
            val ink = if (past) o.ink.copy(alpha = 0.38f) else o.ink
            val sa = g.angle(o.start.mod) - 90f
            val sw = (o.end!!.mod - o.start.mod) / 2f
            val tl = Offset(g.c.x - g.rEvent, g.c.y - g.rEvent)
            drawArc(ink, sa, sw, false, tl, Size(g.rEvent * 2, g.rEvent * 2), style = Stroke(g.eventW))
            if (o.id == focus) arcBrackets(g, o.start.mod, o.end.mod, g.rEvent, g.eventW + 8f, Obs.Ink)
            outerLabel(g, (o.start.mod + o.end.mod) / 2, o.short, span(o.start, o.end), measurer, if (past) Obs.Ink3 else Obs.Ink2, g.rEvent + g.eventW / 2f + 4f)
        }
        // deadlines on the scale, grouped by time
        items.filter { it.kind == ObsKind.Deadline || it.kind == ObsKind.Task }.groupBy { it.start.mod }.forEach { (m, group) ->
            val p = g.point(m, g.rS)
            val urgent = m > now
            group.forEachIndexed { _, o -> drawMark(Mark.Deadline, p, 12f, if (urgent) Obs.Signal else Obs.Ink3) }
            if (group.any { it.id == focus }) {
                drawCircle(Obs.Ink, 10f, p, style = Stroke(1f))
            }
            val label = if (group.size == 1) "Due" else "Due ×${group.size}"
            outerLabel(g, m, label, LocalTime(m / 60, m % 60).hhmm(), measurer, Obs.Signal, g.rEvent + g.eventW / 2f + 4f)
        }
        drawMeridian(g, now)
        drawReadout(g, data, focused, items.isEmpty(), measurer, compact)
    }
}

private fun DrawScope.drawScale(g: DialGeo, now: Int, measurer: TextMeasurer) {
    val tl = Offset(g.c.x - g.rS, g.c.y - g.rS)
    val sz = Size(g.rS * 2, g.rS * 2)
    // elapsed part of the day in silver, the rest as a faint line
    val nowC = now.coerceIn(DialStart, DialEnd)
    drawArc(Obs.Rule, g.angle(DialStart) - 90f, 360f, false, tl, sz, style = Stroke(1f))
    drawArc(Obs.Ink3, g.angle(DialStart) - 90f, (nowC - DialStart) / 2f, false, tl, sz, style = Stroke(1.6f))
    // ticks: hour, half-hour, ten minutes
    var m = DialStart
    while (m < DialEnd) {
        val len = when { m % 60 == 0 -> 9f; m % 30 == 0 -> 5f; else -> 2.5f }
        val col = when { m % 60 == 0 -> Obs.Ink3; else -> Obs.Ink4 }
        drawLine(col, g.point(m, g.rS), g.point(m, g.rS - len), 1f)
        m += 10
    }
    // the seam where 20:00 meets 08:00
    drawLine(Obs.Ink3, g.point(DialStart, g.rS + 2f), g.point(DialStart, g.rStudy - 8f), 1f, pathEffect = Dashed)
    for (h in 8..19) {
        val label = if (h == 8) "08/20" else h.toString().padStart(2, '0')
        val t = measurer.measure(label, Type.mono(if (h % 3 == 0) 11.sp else 9.5.sp, if (h % 3 == 0) Obs.Ink2 else Obs.Ink3))
        val p = g.point(h * 60, g.rNum)
        drawText(t, topLeft = Offset(p.x - t.size.width / 2f, p.y - t.size.height / 2f))
    }
    // inner reference circle bounding the study track
    drawCircle(Obs.Grid, g.rStudy + g.studyW / 2f + 4f, g.c, style = Stroke(1f))
    drawCircle(Obs.Grid, g.rInner, g.c, style = Stroke(1f))
}

private fun DrawScope.bandOutline(g: DialGeo, start: Int, end: Int, r: Float, w: Float, ink: Color, focused: Boolean) {
    val sa = g.angle(start) - 90f
    val sw = (end - start) / 2f
    val ro = r + w / 2f; val ri = r - w / 2f
    drawArc(ink.copy(alpha = ink.alpha * 0.16f), sa, sw, false, Offset(g.c.x - r, g.c.y - r), Size(r * 2, r * 2), style = Stroke(w))
    drawArc(ink, sa, sw, false, Offset(g.c.x - ro, g.c.y - ro), Size(ro * 2, ro * 2), style = Stroke(1.1f))
    drawArc(ink, sa, sw, false, Offset(g.c.x - ri, g.c.y - ri), Size(ri * 2, ri * 2), style = Stroke(1.1f))
    drawLine(ink, g.point(start, ri), g.point(start, ro), 1.1f)
    drawLine(ink, g.point(end, ri), g.point(end, ro), 1.1f)
    if (focused) arcBrackets(g, start, end, r, w + 8f, Obs.Ink)
}

/** A reticle bent to an arc: short corner arms at both ends of a band. */
private fun DrawScope.arcBrackets(g: DialGeo, start: Int, end: Int, r: Float, w: Float, color: Color) {
    val ro = r + w / 2f; val ri = r - w / 2f
    for (edge in listOf(start, end)) {
        drawLine(color, g.point(edge, ri), g.point(edge, ri + 4f), 1f)
        drawLine(color, g.point(edge, ro), g.point(edge, ro - 4f), 1f)
    }
    val arm = 3 // minutes of arc for the bracket arms
    for ((a, b) in listOf(start to start + arm * 2, end - arm * 2 to end)) {
        drawArc(color, g.angle(a) - 90f, (b - a) / 2f, false, Offset(g.c.x - ro, g.c.y - ro), Size(ro * 2, ro * 2), style = Stroke(1f))
        drawArc(color, g.angle(a) - 90f, (b - a) / 2f, false, Offset(g.c.x - ri, g.c.y - ri), Size(ri * 2, ri * 2), style = Stroke(1f))
    }
}

private fun DrawScope.outerLabel(g: DialGeo, m: Int, line1: String, line2: String, measurer: TextMeasurer, color: Color, from: Float) {
    val a = Math.toRadians(g.angle(m).toDouble())
    val sx = sin(a).toFloat()
    val leaderEnd = from + 10f
    drawLine(Obs.Ink4, g.point(m, from), g.point(m, leaderEnd), 1f)
    val t1 = measurer.measure(line1, Type.mono(10.sp, color, medium = true))
    val t2 = measurer.measure(line2, Type.mono(9.5.sp, Obs.Ink3))
    val w = maxOf(t1.size.width, t2.size.width).toFloat()
    val hgt = (t1.size.height + t2.size.height).toFloat()
    val anchor = g.point(m, leaderEnd + 3f)
    val x = when {
        sx > 0.35f -> anchor.x
        sx < -0.35f -> anchor.x - w
        else -> anchor.x - w / 2f
    }
    val cy = -cos(a).toFloat()
    val y = when {
        sx in -0.35f..0.35f && cy < 0 -> anchor.y - hgt
        sx in -0.35f..0.35f -> anchor.y
        else -> anchor.y - hgt / 2f
    }
    val xc = x.coerceIn(0f, size.width - w)
    val alignRight = sx < -0.35f
    fun dx(t: TextLayoutResult) = if (alignRight) w - t.size.width else if (sx in -0.35f..0.35f) (w - t.size.width) / 2f else 0f
    drawText(t1, topLeft = Offset(xc + dx(t1), y))
    drawText(t2, topLeft = Offset(xc + dx(t2), y + t1.size.height))
}

private fun DrawScope.drawMeridian(g: DialGeo, now: Int) {
    val a = g.point(now, g.rInner + 2f)
    val b = g.point(now, g.rEvent + g.eventW / 2f + 3f)
    drawLine(Obs.Signal, a, b, 1.5f)
    // pointer triangle at the outer end
    val tip = g.point(now, g.rEvent + g.eventW / 2f + 3f)
    val base = g.point(now, g.rEvent + g.eventW / 2f + 11f)
    val ang = Math.toRadians(g.angle(now).toDouble())
    val px = cos(ang).toFloat() * 4.5f; val py = sin(ang).toFloat() * 4.5f
    val p = Path().apply { moveTo(tip.x, tip.y); lineTo(base.x + px, base.y + py); lineTo(base.x - px, base.y - py); close() }
    drawPath(p, Obs.Signal)
}

private fun DrawScope.drawReadout(g: DialGeo, data: SampleData, focused: Observation?, empty: Boolean, measurer: TextMeasurer, compact: Boolean) {
    val maxW = (g.rInner * 1.55f).toInt().coerceAtLeast(40)
    fun m(text: String, style: androidx.compose.ui.text.TextStyle, lines: Int = 1) =
        measurer.measure(text, style.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), overflow = TextOverflow.Ellipsis, softWrap = lines > 1, maxLines = lines, constraints = Constraints(maxWidth = maxW))
    val lines = mutableListOf<Pair<TextLayoutResult, Float>>() // layout, gap before
    lines += m("NOW", Type.legend(Obs.Signal)) to 0f
    lines += m(data.now.time.hhmm(), Type.mono(if (compact) 24.sp else 30.sp, Obs.Ink)) to 0f
    if (empty) {
        lines += m("No observations recorded", Type.Small.copy(color = Obs.Ink2), 2) to 12f
        lines += m("Add a course to plot its classes", Type.mono(9.5.sp, Obs.Ink3), 2) to 4f
    } else if (focused != null) {
        val nowAbs = data.now.absMinutes()
        val label = when {
            focused.at.absMinutes() + ((focused.end?.mod ?: focused.start.mod) - focused.start.mod) < nowAbs -> "PAST"
            focused.at.absMinutes() <= nowAbs -> "IN PROGRESS"
            else -> countdown(data.now, focused.at)
        }
        lines += m(focused.short, Type.mono(12.sp, focused.ink, medium = true)) to 12f
        lines += m(span(focused.start, focused.end), Type.mono(10.5.sp, Obs.Ink2)) to 2f
        val meta = focused.meta.removePrefix(focused.short).trim()
        if (!compact && meta.isNotEmpty()) lines += m(meta, Type.mono(9.5.sp, Obs.Ink3)) to 2f
        lines += m(label, Type.mono(10.5.sp, if (label.startsWith("T")) Obs.Signal else Obs.Ink3, medium = true)) to 6f
    }
    val total = lines.sumOf { (it.first.size.height + it.second).toDouble() }.toFloat()
    var y = g.c.y - total / 2f
    lines.forEach { (t, gap) ->
        y += gap
        drawText(t, topLeft = Offset(g.c.x - t.size.width / 2f, y))
        y += t.size.height
    }
}
