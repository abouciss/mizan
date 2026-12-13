package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.plusDays

enum class Nav(val label: String) { Today("Today"), Week("Week"), Tasks("Tasks"), Courses("Courses"), Plan("Plan"), Settings("Settings") }

/**
 * The instrument frame every screen sits in: a bearing strip with the navigation and the
 * clock, and under it the term ruler (the whole term as a scale, with "now" and every
 * deadline plotted on it).
 */
@Composable
fun ObservatoryShell(data: SampleData, active: Nav, content: @Composable (compact: Boolean) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Obs.Navy)) {
        val compact = maxWidth < 1300.dp
        Column(Modifier.fillMaxSize()) {
            BearingStrip(data, active, compact)
            TermRuler(data, compact)
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (compact) 24.dp else 32.dp, vertical = if (compact) 18.dp else 24.dp)) {
                content(compact)
            }
        }
    }
}

private val gutter = 28.dp

@Composable
private fun BearingStrip(data: SampleData, active: Nav, compact: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).background(Obs.NavyDeep).padding(horizontal = if (compact) 24.dp else 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.width(if (compact) 150.dp else 176.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(16.dp)) {
                val r = size.minDimension / 2f
                drawCircle(Obs.Ink2, r - 0.5f, center, style = Stroke(1f))
                drawCircle(Obs.Ink2, r * 0.35f, center, style = Stroke(1f))
                drawLine(Obs.Ink2, Offset(center.x, 0f), Offset(center.x, size.height), 1f)
            }
            Spacer(Modifier.width(10.dp))
            Txt("Daybook", Type.Heading.copy(fontSize = 16.sp, letterSpacing = 1.2.sp))
        }
        Nav.entries.forEach { NavItem(it, it == active) }
        Spacer(Modifier.weight(1f))
        Glyph(Mark.Now, Obs.Signal, size = 11.dp)
        Spacer(Modifier.width(8.dp))
        val d = data.today
        Txt(
            (if (compact) "${d.wdm()}  ${data.now.time.hhmm()}" else "${d.wdm()} ${d.year}  ${data.now.time.hhmm()}").uppercase(),
            Type.mono(11.sp, Obs.Ink2),
        )
        Spacer(Modifier.width(if (compact) 14.dp else 20.dp))
        Box(Modifier.border(1.dp, Obs.Rule).padding(horizontal = 7.dp, vertical = 3.dp)) {
            Legend(if (data.isEmpty) "Prototype · empty sample" else "Prototype · sample data", color = Obs.Ink3)
        }
    }
}

@Composable
private fun NavItem(item: Nav, active: Boolean) {
    val hover = rememberHover()
    Box(
        Modifier.fillMaxHeight().then(hover.modifier).clickable { }
            .drawBehind {
                if (active) {
                    // the bearing pointer: a small triangle resting on the ruler below
                    val cx = size.width / 2f
                    val p = Path().apply { moveTo(cx - 5f, size.height); lineTo(cx + 5f, size.height); lineTo(cx, size.height - 6f); close() }
                    drawPath(p, Obs.Ink)
                }
            }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.reticle(active || hover.on, if (active) Obs.Ink2 else Obs.Ink4, 5.dp).padding(horizontal = 10.dp, vertical = 5.dp)) {
            Txt(item.label, Type.Nav, color = if (active) Obs.Ink else if (hover.on) Obs.Ink else Obs.Ink2)
        }
    }
}

@Composable
private fun TermRuler(data: SampleData, compact: Boolean) {
    val measurer = rememberTextMeasurer()
    val start = termStart(data)
    val totalDays = data.termWeeks * 7
    val nowDay = daysBetween(start, data.today).toFloat() + data.now.time.mod / 1440f
    Row(
        Modifier.fillMaxWidth().height(34.dp).background(Obs.NavyDeep).ruleBottom(Obs.Rule).padding(horizontal = if (compact) 24.dp else 32.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(if (compact) 150.dp else 176.dp)) {
            Legend(data.termName, color = Obs.Ink2)
        }
        Canvas(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 14.dp)) {
            val w = size.width
            val y = 15f
            fun x(day: Float) = day / totalDays * w
            // elapsed and remaining term
            drawLine(Obs.Ink3, Offset(0f, y), Offset(x(nowDay), y), 1f)
            drawLine(Obs.Rule, Offset(x(nowDay), y), Offset(w, y), 1f)
            for (dd in 0..totalDays) {
                val major = dd % 7 == 0
                val len = if (major) 5f else 2f
                drawLine(if (major) Obs.Ink3 else Obs.Ink4, Offset(x(dd.toFloat()), y), Offset(x(dd.toFloat()), y + len), 1f)
            }
            for (wk in 1..data.termWeeks) {
                val current = wk == data.termWeek
                val label = measurer.measure("$wk", Type.mono(9.sp, if (current) Obs.Ink else Obs.Ink4, medium = current))
                drawText(label, topLeft = Offset(x((wk - 1) * 7 + 3.5f) - label.size.width / 2f, y + 3f))
            }
            // deadlines, stacked when they share a day
            val stack = HashMap<Long, Int>()
            data.assignments.sortedBy { it.due.absMinutes() }.forEach { a ->
                val d = daysBetween(start, a.due.date)
                val k = stack.getOrElse(d) { 0 }; stack[d] = k + 1
                val ink = if (a.submitted) Obs.Ink4 else Obs.ink(data.course(a.courseId))
                drawMark(if (a.isExam) Mark.Exam else Mark.Deadline, Offset(x(d + a.due.time.mod / 1440f), y - 6f - k * 7f), 6f, ink)
            }
            // now
            val nx = x(nowDay)
            drawLine(Obs.Signal, Offset(nx, 2f), Offset(nx, y + 6f), 1.4f)
        }
        Row(Modifier.width(if (compact) 170.dp else 220.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
            val endDate = start.plusDays(totalDays - 1)
            Txt(
                if (compact) "WK ${data.termWeek}/${data.termWeeks}  ENDS ${endDate.dm().uppercase()}"
                else "TERM WEEK ${data.termWeek} OF ${data.termWeeks}   ENDS ${endDate.dm().uppercase()}",
                Type.mono(10.sp, Obs.Ink3),
            )
        }
    }
}
