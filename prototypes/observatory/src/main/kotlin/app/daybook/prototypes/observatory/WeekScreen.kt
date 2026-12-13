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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.isoWeek
import app.daybook.prototypes.minutesText
import app.daybook.prototypes.fullName
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

private const val H0 = 8
private const val H1 = 20

/** One block on the week chart: an event or a planned study session. */
private data class Block(
    val id: String,
    val date: LocalDate,
    val start: LocalTime,
    val end: LocalTime,
    val title: String,
    val code: String?,
    val detail: String,
    val ink: Color,
    val kind: EventKind?, // null: study
    var lane: Int = 0,
    var lanes: Int = 1,
)

private fun blocks(data: SampleData): List<Block> {
    val out = mutableListOf<Block>()
    data.events.filter { it.start != null }.forEach { e ->
        val c = data.course(e.courseId)
        out += Block(e.id, e.date, e.start!!, e.end!!, e.title, c?.code, listOfNotNull(kindName(e.kind), e.location).joinToString("   "), Obs.ink(c), e.kind)
    }
    data.plan.forEach { s ->
        val c = data.course(s.courseId)
        out += Block("plan-${s.date}-${s.start}", s.date, s.start, s.end, s.title, c?.code, "Planned study   part ${s.part} of ${s.parts}", Obs.ink(c), null)
    }
    // lanes for blocks that overlap in time on the same day
    out.groupBy { it.date }.values.forEach { day ->
        val sorted = day.sortedBy { it.start.mod }
        var cluster = mutableListOf<Block>()
        var clusterEnd = -1
        fun close() { val n = (cluster.maxOfOrNull { it.lane } ?: 0) + 1; cluster.forEach { it.lanes = n }; cluster = mutableListOf() }
        sorted.forEach { b ->
            if (b.start.mod >= clusterEnd && cluster.isNotEmpty()) close()
            val used = cluster.filter { it.end.mod > b.start.mod }.map { it.lane }.toSet()
            b.lane = generateSequence(0) { it + 1 }.first { it !in used }
            cluster += b
            clusterEnd = maxOf(clusterEnd, b.end.mod)
        }
        close()
    }
    return out
}

@Composable
fun WeekScreen(data: SampleData) = ObservatoryShell(data, Nav.Week) { compact ->
    val all = remember(data) { blocks(data) }
    var hovered by remember { mutableStateOf<String?>(null) }
    var view by remember { mutableIntStateOf(1) }
    val selected = hovered ?: "hist-Class-TUESDAY"
    val axisW = 58.dp
    Column(Modifier.fillMaxSize()) {
        WeekHeader(data, compact, view) { view = it }
        Spacer(Modifier.height(if (compact) 12.dp else 18.dp))
        // day headers
        Row(Modifier.fillMaxWidth().height(44.dp)) {
            Spacer(Modifier.width(axisW))
            data.weekDays.forEach { d -> DayHead(data, d, Modifier.weight(1f).fillMaxHeight()) }
        }
        // all-day items and deadlines
        Row(Modifier.fillMaxWidth().height(28.dp).ruleTop(Obs.Rule).ruleBottom(Obs.Rule)) {
            Box(Modifier.width(axisW).fillMaxHeight(), contentAlignment = Alignment.CenterStart) { Legend("Due", color = Obs.Ink4) }
            data.weekDays.forEach { d -> DueCell(data, d, Modifier.weight(1f).fillMaxHeight()) }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val gridW = maxWidth - axisW
            val colW = gridW / 7
            val hourH = maxHeight / (H1 - H0)
            ChartGrid(data, axisW, compact)
            fun x(d: LocalDate): Dp = axisW + colW * daysBetween(data.weekStart, d).toInt()
            fun y(t: LocalTime): Dp = hourH * ((t.mod - H0 * 60) / 60f)
            all.forEach { b ->
                val w = (colW - 6.dp) / b.lanes
                BlockView(
                    data, b, b.id == selected, hourH,
                    Modifier.offset(x(b.date) + 3.dp + w * b.lane, y(b.start) + 1.dp).size(w - 2.dp, y(b.end) - y(b.start) - 2.dp),
                ) { hovered = it }
            }
            // timed deadlines on the grid: a diamond on the column edge and a dashed rule
            data.assignments.filter { !it.submitted && !it.isExam && it.due.date in data.weekDays && it.due.time.hour in H0 until H1 }.forEach { a ->
                val yy = y(a.due.time)
                Canvas(Modifier.offset(x(a.due.date), yy - 5.dp).size(colW, 10.dp)) {
                    val cy = size.height / 2f
                    drawLine(Obs.Signal, Offset(8f, cy), Offset(size.width - 4f, cy), 1f, pathEffect = Dashed)
                    drawMark(Mark.Deadline, Offset(5f, cy), 10f, Obs.Signal)
                }
            }
            // the present: solid across today, dotted across the rest of the week
            val ny = y(data.now.time)
            Canvas(Modifier.offset(0.dp, ny - 6.dp).size(maxWidth, 12.dp)) {
                val cy = size.height / 2f
                val ax = axisW.toPx()
                val c = colW.toPx()
                val ti = daysBetween(data.weekStart, data.today).toInt()
                drawLine(Obs.Signal.copy(alpha = 0.45f), Offset(ax, cy), Offset(size.width, cy), 1f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(1f, 4f)))
                drawLine(Obs.Signal, Offset(ax + c * ti, cy), Offset(ax + c * (ti + 1), cy), 1.6f)
                val p = Path().apply { moveTo(ax, cy); lineTo(ax - 7f, cy - 4.5f); lineTo(ax - 7f, cy + 4.5f); close() }
                drawPath(p, Obs.Signal)
            }
            Box(Modifier.offset(0.dp, ny - 8.dp).width(axisW - 10.dp).height(16.dp).background(Obs.Navy), contentAlignment = Alignment.CenterEnd) {
                Txt(data.now.time.hhmm(), Type.mono(10.sp, Obs.Signal, medium = true))
            }
            // annotation for the selected block
            all.firstOrNull { it.id == selected }?.let { b ->
                val di = daysBetween(data.weekStart, b.date).toInt()
                val cw = colW - 18.dp
                val toLeft = di > 0
                val ax = if (toLeft) x(b.date) - cw - 12.dp else x(b.date) + colW + 12.dp
                Callout(data, b, Modifier.offset(ax, y(b.start)).width(cw), toLeft)
            }
        }
        WeekFooter(data, axisW)
    }
}

@Composable
private fun WeekHeader(data: SampleData, compact: Boolean, view: Int, onView: (Int) -> Unit) {
    val first = data.weekDays.first(); val last = data.weekDays.last()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Txt("${first.day}–${last.day} ${last.month.fullName} ${last.year}", if (compact) Type.Title else Type.Display)
                Spacer(Modifier.width(14.dp))
                Txt("W${first.isoWeek()}   TERM WEEK ${data.termWeek}/${data.termWeeks}", Type.mono(11.sp, Obs.Ink3), Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                data.courses.forEach { c ->
                    Box(Modifier.size(8.dp).background(Obs.ink(c)))
                    Spacer(Modifier.width(6.dp))
                    Txt(c.code, Type.mono(10.sp, Obs.Ink2))
                    Spacer(Modifier.width(14.dp))
                }
                Spacer(Modifier.width(6.dp))
                LegendKey(Mark.Event, "Class", Obs.Ink2)
                LegendKey(Mark.Study, "Planned study", Obs.Ink2)
                LegendKey(Mark.Exam, "Exam", Obs.Ink2)
                LegendKey(Mark.Deadline, "Due", Obs.Signal)
            }
        }
        Spacer(Modifier.weight(1f))
        StepButton(left = true)
        Spacer(Modifier.width(6.dp))
        InstrumentButton("This week", emphasised = false)
        Spacer(Modifier.width(6.dp))
        StepButton(left = false)
        Spacer(Modifier.width(16.dp))
        Selector(listOf("Day", "Week", "Term"), view, onView)
    }
}

/** Previous / next: an outlined square with a hairline triangle and the target week in mono. */
@Composable
private fun StepButton(left: Boolean) {
    val hover = rememberHover()
    Box(
        Modifier.size(32.dp).then(hover.modifier).clickable { }.border(1.dp, if (hover.on) Obs.RuleStrong else Obs.Rule)
            .reticle(hover.on, Obs.Ink3, 5.dp, (-3).dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(10.dp)) {
            val w = size.width; val h = size.height
            val p = if (left) Path().apply { moveTo(w * 0.8f, 0f); lineTo(w * 0.8f, h); lineTo(w * 0.1f, h / 2f); close() }
            else Path().apply { moveTo(w * 0.2f, 0f); lineTo(w * 0.2f, h); lineTo(w * 0.9f, h / 2f); close() }
            drawPath(p, if (hover.on) Obs.Ink else Obs.Ink2, style = Stroke(1.1f))
        }
    }
}

@Composable
private fun DayHead(data: SampleData, d: LocalDate, modifier: Modifier) {
    val isToday = d == data.today
    val past = d < data.today
    Box(modifier.padding(horizontal = 3.dp, vertical = 2.dp).reticle(isToday, Obs.Ink2, 7.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        Row(verticalAlignment = Alignment.Bottom) {
            Txt(d.dayOfWeek.shortName.uppercase(), Type.legend(if (isToday) Obs.Ink else if (past) Obs.Ink4 else Obs.Ink3), Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.width(8.dp))
            Txt("${d.day}", Type.Title.copy(fontSize = 22.sp, lineHeight = 26.sp), color = if (isToday) Obs.Ink else if (past) Obs.Ink3 else Obs.Ink2)
            if (isToday) {
                Spacer(Modifier.width(8.dp))
                Legend("today", Modifier.padding(bottom = 4.dp), color = Obs.Signal)
            }
        }
    }
}

@Composable
private fun DueCell(data: SampleData, d: LocalDate, modifier: Modifier) {
    val allDay = data.eventsOn(d).filter { it.start == null }
    val due = data.assignments.filter { it.due.date == d && !it.isExam }
    Row(modifier.ruleLeft(Obs.Grid).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        allDay.firstOrNull()?.let {
            Box(Modifier.weight(1f).border(1.dp, Obs.RuleStrong).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Txt(it.title, Type.mono(9.5.sp, Obs.Ink2))
            }
        }
        if (allDay.isEmpty()) due.firstOrNull()?.let { a ->
            val ink = if (a.submitted) Obs.Ink4 else Obs.Signal
            Glyph(Mark.Deadline, ink, size = 9.dp)
            Spacer(Modifier.width(5.dp))
            Txt("${a.due.time.hhmm()}  ${a.title}", Type.mono(9.5.sp, if (a.submitted) Obs.Ink4 else Obs.Ink2), Modifier.weight(1f))
        }
    }
}

@Composable
private fun ChartGrid(data: SampleData, axisW: Dp, compact: Boolean) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxSize()) {
        val ax = axisW.toPx()
        val w = size.width - ax
        val cw = w / 7f
        val hh = size.height / (H1 - H0)
        // columns
        for (i in 0..7) drawLine(Obs.Grid, Offset(ax + i * cw, 0f), Offset(ax + i * cw, size.height), 1f)
        // hour rules, quarter ticks on the axis, crosses at intersections
        for (h in H0..H1) {
            val y = (h - H0) * hh
            drawLine(Obs.Grid, Offset(ax, y), Offset(size.width, y), 1f)
            drawLine(Obs.Ink3, Offset(ax - 8f, y), Offset(ax, y), 1f)
            for (i in 0..7) {
                val x = ax + i * cw
                drawLine(Obs.Ink4, Offset(x - 3f, y), Offset(x + 3f, y), 1f)
                drawLine(Obs.Ink4, Offset(x, y - 3f), Offset(x, y + 3f), 1f)
            }
            if (h < H1) for (q in 1..3) {
                val yy = y + q * hh / 4f
                drawLine(Obs.Ink4, Offset(ax - if (q == 2) 5f else 3f, yy), Offset(ax, yy), 1f)
            }
            if (h < H1 && h > H0 || h == H0) {
                val t = measurer.measure("${h.toString().padStart(2, '0')}:00", Type.mono(10.sp, Obs.Ink3))
                drawText(t, topLeft = Offset(ax - 12f - t.size.width, y + 2f))
            }
        }
        // past part of the week: a fine hatch on elapsed time today and before
        val ti = daysBetween(data.weekStart, data.today).toInt()
        val nowY = ((data.now.time.mod - H0 * 60) / 60f) * hh
        drawLine(Obs.Rule, Offset(ax, 0f), Offset(ax, size.height), 1f)
        for (i in 0..ti) {
            val bottom = if (i < ti) size.height else nowY
            drawRect(Obs.NavyDeep.copy(alpha = 0.55f), Offset(ax + i * cw + 1f, 0f), androidx.compose.ui.geometry.Size(cw - 1f, bottom))
        }
    }
}

@Composable
private fun BlockView(data: SampleData, b: Block, selected: Boolean, hourH: Dp, modifier: Modifier, onHover: (String?) -> Unit) {
    val hover = rememberHover()
    androidx.compose.runtime.LaunchedEffect(hover.on) { onHover(if (hover.on) b.id else null) }
    val end = LocalDateTime(b.date, b.end)
    val past = end.absMinutes() <= data.now.absMinutes()
    val ink = if (past) b.ink.copy(alpha = 0.5f) else b.ink
    val study = b.kind == null
    val courseless = b.code == null
    Box(
        modifier.then(hover.modifier).clickable { }
            .drawBehind {
                when {
                    study -> drawRect(ink, style = Stroke(1f, pathEffect = Dashed))
                    b.kind == EventKind.OfficeHours || courseless -> drawRect(ink, style = Stroke(1f))
                    else -> {
                        drawRect(ink.copy(alpha = if (past) 0.08f else 0.17f))
                        drawRect(ink, Offset.Zero, androidx.compose.ui.geometry.Size(2f, size.height))
                    }
                }
            }
            .reticle(selected || hover.on, Obs.Ink, 6.dp, (-3).dp)
            .padding(start = 7.dp, end = 4.dp, top = 3.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (b.kind == EventKind.Exam) { Glyph(Mark.Exam, ink, size = 9.dp); Spacer(Modifier.width(4.dp)) }
                if (study) { Glyph(Mark.Study, ink, size = 8.dp); Spacer(Modifier.width(4.dp)) }
                Txt(b.title, Type.Small.copy(fontSize = 12.sp, lineHeight = 14.sp), color = if (past) Obs.Ink3 else if (study) Obs.Ink2 else Obs.Ink)
            }
            if (hourH * ((b.end.mod - b.start.mod) / 60f) > 30.dp) {
                Txt(span(b.start, b.end), Type.mono(9.sp, if (past) Obs.Ink4 else Obs.Ink3))
            }
        }
    }
}

@Composable
private fun Callout(data: SampleData, b: Block, modifier: Modifier, toLeft: Boolean) {
    val at = LocalDateTime(b.date, b.start)
    Box(modifier.background(Obs.NavyDeep).border(1.dp, Obs.RuleStrong).drawBehind {
        // leader to the block
        val y = 10f
        if (toLeft) drawLine(Obs.Ink2, Offset(size.width, y), Offset(size.width + 12.dp.toPx(), y), 1f)
        else drawLine(Obs.Ink2, Offset(0f, y), Offset(-10.dp.toPx(), y), 1f)
    }.padding(horizontal = 10.dp, vertical = 7.dp)) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(b.code ?: "Personal", Type.mono(10.sp, b.ink, medium = true))
                Spacer(Modifier.weight(1f))
                Txt(countdown(data.now, at), Type.mono(10.sp, if (at.absMinutes() > data.now.absMinutes()) Obs.Signal else Obs.Ink3))
            }
            Txt(b.title, Type.Small, color = Obs.Ink, maxLines = 2)
            Txt(span(b.start, b.end), Type.mono(9.5.sp, Obs.Ink2))
            Txt(minutesText(b.end.mod - b.start.mod), Type.mono(9.5.sp, Obs.Ink3))
            Txt(b.detail, Type.mono(9.5.sp, Obs.Ink3))
        }
    }
}

@Composable
private fun WeekFooter(data: SampleData, axisW: Dp) {
    Row(Modifier.fillMaxWidth().ruleTop(Obs.Rule).padding(top = 6.dp)) {
        Column(Modifier.width(axisW)) {
            Legend("Class", color = Obs.Ink4)
            Legend("Study", color = Obs.Ink4)
        }
        data.weekDays.forEach { d ->
            val cls = data.eventsOn(d).filter { it.courseId != null && it.start != null && it.kind != EventKind.Appointment }.sumOf { it.end!!.mod - it.start!!.mod }
            val st = data.planOn(d).sumOf { it.end.mod - it.start.mod }
            Column(Modifier.weight(1f).padding(start = 9.dp)) {
                Txt(if (cls == 0) "–" else minutesText(cls), Type.mono(9.5.sp, Obs.Ink2))
                Txt(if (st == 0) "–" else minutesText(st), Type.mono(9.5.sp, Obs.Ink3))
            }
        }
    }
}
