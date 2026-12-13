package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Assignment
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.isoWeek
import app.daybook.prototypes.minutesText
import app.daybook.prototypes.plusDays
import app.daybook.prototypes.relativeTo
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/** Everything on today's dial, in time order. */
fun observations(data: SampleData): List<Observation> {
    val d = data.today
    val out = mutableListOf<Observation>()
    data.eventsOn(d).filter { it.start != null }.forEach { e ->
        val c = data.course(e.courseId)
        out += Observation(
            e.id, ObsKind.Event, e.title, shortLabel(data, e),
            listOfNotNull(c?.code, kindName(e.kind).takeIf { e.kind != app.daybook.prototypes.EventKind.Class }, e.location).joinToString("   "),
            e.start!!, e.end, Obs.ink(c), Mark.Event, LocalDateTime(d, e.start!!),
        )
    }
    data.planOn(d).forEach { s ->
        val c = data.course(s.courseId)
        out += Observation(
            "plan-${s.title}-${s.start}", ObsKind.Study, s.title, "${c?.code ?: ""} study".trim(),
            "${c?.code ?: "Study"}   part ${s.part} of ${s.parts}", s.start, s.end, Obs.ink(c), Mark.Study, LocalDateTime(d, s.start),
        )
    }
    data.assignments.filter { it.due.date == d && !it.submitted }.forEach { a ->
        val c = data.course(a.courseId)
        out += Observation(
            a.id, ObsKind.Deadline, "${a.title} due", "${c?.code} due",
            "${c?.code}   ${a.loggedMinutes} of ${a.estimateMinutes} min logged", a.due.time, null, Obs.ink(c),
            if (a.isExam) Mark.Exam else Mark.Deadline, a.due,
        )
    }
    data.tasks.filter { it.due == d && it.dueTime != null && !it.done }.forEach { t ->
        val c = data.course(t.courseId)
        val meta = listOfNotNull("Task", c?.code, if (t.subtasksTotal > 0) "${t.subtasksDone}/${t.subtasksTotal} subtasks" else null).joinToString("   ")
        out += Observation(t.id, ObsKind.Task, t.title, c?.code ?: "Task", meta, t.dueTime!!, null, Obs.ink(c), Mark.Deadline, LocalDateTime(d, t.dueTime!!))
    }
    return out.sortedWith(compareBy({ it.start.mod }, { it.kind.ordinal }))
}

@Composable
fun TodayScreen(data: SampleData) = ObservatoryShell(data, Nav.Today) { compact ->
    val items = remember(data) { observations(data) }
    var hovered by remember { mutableStateOf<String?>(null) }
    val nowAbs = data.now.absMinutes()
    val next = items.firstOrNull { it.kind == ObsKind.Event && it.at.absMinutes() >= nowAbs }?.id
    val focus = hovered ?: next
    val side = if (compact) 318.dp else 384.dp
    val gap = if (compact) 22.dp else 36.dp

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            DayHeader(data, items, compact)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val s = minOf(maxWidth, maxHeight)
                DayDial(data, items, focus, { hovered = it }, compact, Modifier.size(s))
            }
            DialFooter(data)
        }
        Spacer(Modifier.width(gap))
        Ephemeris(data, items, focus, { hovered = it }, Modifier.width(side).fillMaxHeight())
        Spacer(Modifier.width(gap))
        if (data.isEmpty) BeginColumn(data, Modifier.width(side).fillMaxHeight())
        else DueColumn(data, Modifier.width(side).fillMaxHeight())
    }
}

@Composable
private fun DayHeader(data: SampleData, items: List<Observation>, compact: Boolean) {
    val d = data.today
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Txt("${d.dayOfWeek.fullName} ${d.day} ${d.month.fullName}", if (compact) Type.Title else Type.Display)
            Spacer(Modifier.width(14.dp))
            Txt("W${d.isoWeek()}   DAY ${d.dayOfWeek.ordinal + 1}/7", Type.mono(11.sp, Obs.Ink3), Modifier.padding(bottom = 6.dp))
        }
        Spacer(Modifier.height(4.dp))
        val events = items.count { it.kind == ObsKind.Event }
        val study = items.filter { it.kind == ObsKind.Study }
        val due = items.count { it.kind == ObsKind.Deadline || it.kind == ObsKind.Task }
        val studyMin = study.sumOf { it.end!!.mod - it.start.mod }
        val line = if (data.isEmpty) "Nothing plotted yet. Add a course and its weekly meetings to fill the dial."
        else "$events meetings, ${study.size} planned study blocks (${minutesText(studyMin)}) and $due timed deadlines. " +
            (items.firstOrNull { it.kind == ObsKind.Event && it.at.absMinutes() >= data.now.absMinutes() }?.let { "Next: ${it.title} at ${it.start.hhmm()}." } ?: "")
        Txt(line, Type.BodyLight, maxLines = 2)
    }
}

@Composable
private fun DialFooter(data: SampleData) {
    val planned = data.planOn(data.today).sumOf { it.end.mod - it.start.mod }
    Column(Modifier.fillMaxWidth().ruleTop(Obs.Grid).padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LegendKey(Mark.Event, "Class, event", Obs.Ink2)
            LegendKey(Mark.Study, "Planned study", Obs.Ink2)
            LegendKey(Mark.Deadline, "Deadline", Obs.Signal)
            LegendKey(Mark.Now, "Now", Obs.Signal)
        }
        Spacer(Modifier.height(8.dp))
        Gauge("Study planned today", planned, data.dailyStudyLimitMinutes, "${minutesText(planned)} of ${minutesText(data.dailyStudyLimitMinutes)} daily limit")
    }
}

@Composable
fun LegendKey(mark: Mark, label: String, color: androidx.compose.ui.graphics.Color) {
    Row(Modifier.padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Glyph(mark, color, size = 9.dp)
        Spacer(Modifier.width(5.dp))
        Txt(label, Type.mono(9.5.sp, Obs.Ink3))
    }
}

/** A linear gauge: a short scale with the reading in mono. */
@Composable
private fun Gauge(label: String, value: Int, max: Int, reading: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Legend(label)
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.width(72.dp).height(9.dp)) {
            val y = size.height / 2f
            drawLine(Obs.Rule, Offset(0f, y), Offset(size.width, y), 1f)
            for (i in 0..4) { val x = i / 4f * size.width; drawLine(Obs.Ink4, Offset(x.coerceIn(0.5f, size.width - 0.5f), y - 3f), Offset(x.coerceIn(0.5f, size.width - 0.5f), y + 3f), 1f) }
            drawLine(Obs.Ink2, Offset(0f, y), Offset(size.width * (value.toFloat() / max).coerceIn(0f, 1f), y), 3f)
        }
        Spacer(Modifier.width(8.dp))
        Txt(reading, Type.mono(10.sp, Obs.Ink2))
    }
}

@Composable
private fun Ephemeris(data: SampleData, items: List<Observation>, focus: String?, onHover: (String?) -> Unit, modifier: Modifier) {
    val nowAbs = data.now.absMinutes()
    Column(modifier) {
        SectionRule("Ephemeris  ${data.today.wdm()}", figure = "${items.size} entries")
        Spacer(Modifier.height(8.dp))
        val before = items.filter { it.at.absMinutes() < nowAbs }
        val after = items.filter { it.at.absMinutes() >= nowAbs }
        before.forEach { EphemerisRow(data, it, true, it.id == focus, onHover) }
        if (items.isNotEmpty()) NowRow(data)
        after.forEach { EphemerisRow(data, it, false, it.id == focus, onHover) }
        if (items.isNotEmpty()) Tomorrow(data, Modifier.weight(1f).fillMaxWidth())
        if (items.isEmpty()) {
            EmptyTrack(data)
            Spacer(Modifier.height(14.dp))
            Txt("No classes, study sessions or deadlines today.", Type.Small, color = Obs.Ink2)
            Spacer(Modifier.height(4.dp))
            Txt("Entries appear here in time order, with a countdown to each.", Type.mono(10.sp, Obs.Ink3), maxLines = 2)
        }
    }
}

/** A look ahead at tomorrow, as many rows as the column has room for. */
@Composable
private fun Tomorrow(data: SampleData, modifier: Modifier) {
    val d = data.today.plusDays(1)
    val rows = (data.eventsOn(d).filter { it.start != null }.map { e -> Triple(e.start!!, e.title, Obs.ink(data.course(e.courseId)) to Mark.Event) } +
        data.planOn(d).map { s -> Triple(s.start, s.title, Obs.ink(data.course(s.courseId)) to Mark.Study) }).sortedBy { it.first.mod }
    BoxWithConstraints(modifier.padding(top = 18.dp)) {
        val fit = ((maxHeight.value - 30) / 24).toInt()
        if (fit >= 2 && rows.isNotEmpty()) Column {
            SectionRule("Tomorrow  ${d.wdm()}", figure = "${rows.size} entries")
            Spacer(Modifier.height(4.dp))
            val shown = if (rows.size > fit) rows.take(fit - 1) else rows
            shown.forEach { (t, title, im) ->
                Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(t.hhmm(), Type.mono(10.sp, Obs.Ink3), Modifier.width(48.dp).padding(start = 6.dp))
                    Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) { Glyph(im.second, im.first, size = 9.dp) }
                    Spacer(Modifier.width(8.dp))
                    Txt(title, Type.Small, Modifier.weight(1f))
                }
            }
            if (rows.size > fit) Txt("+${rows.size - shown.size} more in the week chart", Type.mono(9.5.sp, Obs.Ink3), Modifier.padding(start = 76.dp, top = 2.dp))
        }
    }
}

/** The empty ephemeris: the hour axis with nothing on it, and the meridian in place. */
@Composable
private fun EmptyTrack(data: SampleData) {
    for (h in 8..19) {
        Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("${h.toString().padStart(2, '0')}:00", Type.mono(10.sp, Obs.Ink4), Modifier.width(48.dp).padding(start = 6.dp))
            Box(
                Modifier.width(20.dp).fillMaxHeight().drawBehind {
                    drawLine(Obs.Rule, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1f, pathEffect = Dashed)
                    drawLine(Obs.Ink4, Offset(size.width / 2f - 4f, size.height / 2f), Offset(size.width / 2f + 4f, size.height / 2f), 1f)
                },
            )
            Canvas(Modifier.weight(1f).height(1.dp)) { drawLine(Obs.Grid, Offset(6f, 0.5f), Offset(size.width, 0.5f), 1f) }
        }
        if (h == data.now.hour) NowRow(data)
    }
}

@Composable
private fun NowRow(data: SampleData) {
    Row(Modifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(data.now.time.hhmm(), Type.mono(11.sp, Obs.Signal, medium = true), Modifier.width(48.dp))
        Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) { Glyph(Mark.Now, Obs.Signal, size = 12.dp) }
        Canvas(Modifier.weight(1f).height(2.dp)) { drawLine(Obs.Signal, Offset(4f, 1f), Offset(size.width, 1f), 1.2f) }
        Spacer(Modifier.width(8.dp))
        Legend("Now", color = Obs.Signal)
    }
}

@Composable
private fun EphemerisRow(data: SampleData, o: Observation, past: Boolean, focused: Boolean, onHover: (String?) -> Unit) {
    val hover = rememberHover()
    androidx.compose.runtime.LaunchedEffect(hover.on) { if (hover.on) onHover(o.id) else onHover(null) }
    val lead = if (past) Obs.Ink3 else Obs.Ink
    Row(
        Modifier.fillMaxWidth().height(40.dp).then(hover.modifier).clickable { }
            .drawBehind { if (focused) drawRect(Obs.NavyLift) }
            .reticle(focused, Obs.Ink2, 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(48.dp).padding(start = 6.dp)) {
            Txt(o.start.hhmm(), Type.mono(11.sp, if (past) Obs.Ink3 else Obs.Ink2))
            if (o.end != null) Txt(o.end.hhmm(), Type.mono(9.5.sp, Obs.Ink4))
        }
        Box(
            Modifier.width(20.dp).fillMaxHeight().drawBehind {
                drawLine(Obs.Rule, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1f)
            },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(12.dp).drawBehind { drawCircle(if (focused) Obs.NavyLift else Obs.Navy, size.minDimension / 2f) })
            val ink = when {
                o.kind == ObsKind.Deadline || o.kind == ObsKind.Task -> if (past) Obs.Ink3 else Obs.Signal
                past -> o.ink.copy(alpha = 0.5f)
                else -> o.ink
            }
            Glyph(o.mark, ink, size = 10.dp)
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Txt(o.title, Type.Body, color = lead)
            Txt(o.meta, Type.mono(9.5.sp, Obs.Ink3))
        }
        Spacer(Modifier.width(8.dp))
        val isNext = focused && !past
        Txt(
            if (past) "done" else countdown(data.now, o.at),
            Type.mono(10.sp, if (past) Obs.Ink4 else if (isNext) Obs.Signal else Obs.Ink3),
            Modifier.padding(end = 6.dp),
        )
    }
}

@Composable
private fun DueColumn(data: SampleData, modifier: Modifier) {
    val done = remember { mutableStateMapOf<String, Boolean>() }
    fun isDone(t: Task) = done[t.id] ?: t.done
    val overdue = data.tasks.filter { data.overdue(it) }
    val today = data.tasks.filter { it.due == data.today }.sortedWith(compareBy({ it.done }, { it.dueTime?.mod ?: 9999 }))
    Column(modifier) {
        SectionRule("Overdue", figure = "${overdue.size}", color = Obs.Signal)
        Spacer(Modifier.height(4.dp))
        overdue.forEach { TaskLine(data, it, isDone(it)) { done[it.id] = !isDone(it) } }
        Spacer(Modifier.height(14.dp))
        SectionRule("Due today", figure = "${today.count { isDone(it) }} of ${today.size} done")
        Spacer(Modifier.height(4.dp))
        today.forEach { TaskLine(data, it, isDone(it)) { done[it.id] = !isDone(it) } }
        Spacer(Modifier.height(16.dp))
        val horizon = 10
        val upcoming = data.assignments.filter { !it.submitted && it.due.absMinutes() >= data.now.absMinutes() && daysBetween(data.today, it.due.date) <= horizon }
            .sortedBy { it.due.absMinutes() }
        SectionRule("Deadlines", figure = "next $horizon days")
        Spacer(Modifier.height(8.dp))
        ApproachChart(data, upcoming, horizon)
        Spacer(Modifier.height(10.dp))
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val fit = ((maxHeight.value - 18) / 44).toInt().coerceAtLeast(1)
            Column {
                upcoming.take(fit).forEach { DeadlineLine(data, it) }
                if (upcoming.size > fit) Txt("+${upcoming.size - fit} more on the chart above", Type.mono(9.5.sp, Obs.Ink3), Modifier.padding(top = 4.dp))
            }
        }
    }
}

@Composable
fun TaskLine(data: SampleData, t: Task, isDone: Boolean, onToggle: () -> Unit) {
    val hover = rememberHover()
    val c = data.course(t.courseId)
    Row(
        Modifier.fillMaxWidth().height(28.dp).then(hover.modifier).drawBehind { if (hover.on) drawRect(Obs.NavyLift) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp).clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
            Glyph(if (isDone) Mark.Done else Mark.Task, if (isDone) Obs.Ink4 else Obs.Ink2, size = 11.dp)
        }
        Spacer(Modifier.width(6.dp))
        Txt(t.title, Type.Body, Modifier.weight(1f), color = if (isDone) Obs.Ink4 else Obs.Ink)
        if (t.recurring) { Spacer(Modifier.width(6.dp)); Glyph(Mark.Recurring, Obs.Ink3, size = 10.dp) }
        if (c != null) { Spacer(Modifier.width(8.dp)); Txt(c.code, Type.mono(9.5.sp, if (isDone) Obs.Ink4 else Obs.ink(c))) }
        Spacer(Modifier.width(8.dp))
        val right = when {
            isDone -> "done"
            data.overdue(t) -> "${daysBetween(t.due!!, data.today)}d late"
            t.dueTime != null -> t.dueTime!!.hhmm()
            else -> "today"
        }
        Txt(right, Type.mono(10.sp, if (data.overdue(t) && !isDone) Obs.Signal else Obs.Ink3), Modifier.width(48.dp), align = androidx.compose.ui.text.style.TextAlign.End)
    }
}

/** Deadlines over the next days: one lane per course, marks at the exact due time. */
@Composable
private fun ApproachChart(data: SampleData, items: List<Assignment>, horizon: Int) {
    val measurer = rememberTextMeasurer()
    val courses = data.courses.filter { c -> items.any { it.courseId == c.id } }
    val lane = 17f
    Canvas(Modifier.fillMaxWidth().height((courses.size * lane + 26).dp)) {
        val left = 62f
        val w = size.width - left - 4f
        val span = (horizon + 1) * 1440f
        val t0 = absMinutes(data.today, LocalTime(0, 0))
        fun x(abs: Long) = left + (abs - t0) / span * w
        val top = 2f
        val bottom = top + courses.size * lane
        // day grid
        for (i in 0..horizon + 1) {
            val xx = left + i * 1440f / span * w
            drawLine(Obs.Grid, Offset(xx, top), Offset(xx, bottom), 1f)
            drawLine(Obs.Ink4, Offset(xx, bottom), Offset(xx, bottom + 3f), 1f)
            if (i <= horizon) {
                val date = data.today.plusDays(i)
                val weekend = date.dayOfWeek.ordinal >= 5
                val t = measurer.measure("${date.day}", Type.mono(9.sp, if (i == 0) Obs.Ink else if (weekend) Obs.Ink4 else Obs.Ink3))
                drawText(t, topLeft = Offset(xx + (1440f / span * w - t.size.width) / 2f, bottom + 4f))
            }
        }
        courses.forEachIndexed { i, c ->
            val y = top + i * lane + lane / 2f
            drawLine(Obs.Rule, Offset(left, y), Offset(left + w, y), 1f, pathEffect = Dashed)
            val t = measurer.measure(c.code, Type.mono(9.5.sp, Obs.ink(c)))
            drawText(t, topLeft = Offset(0f, y - t.size.height / 2f))
            items.filter { it.courseId == c.id }.forEach { a ->
                drawMark(if (a.isExam) Mark.Exam else Mark.Deadline, Offset(x(a.due.absMinutes()), y), 10f, Obs.ink(c))
            }
        }
        val nx = x(data.now.absMinutes())
        drawLine(Obs.Signal, Offset(nx, top - 2f), Offset(nx, bottom + 2f), 1.4f)
    }
}

@Composable
private fun DeadlineLine(data: SampleData, a: Assignment) {
    val c = data.course(a.courseId)
    val ink = Obs.ink(c)
    val hours = a.due.absMinutes() - data.now.absMinutes()
    Column(Modifier.fillMaxWidth().height(44.dp).padding(vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(if (a.isExam) Mark.Exam else Mark.Deadline, ink, size = 10.dp)
            Spacer(Modifier.width(8.dp))
            Txt(a.title, Type.Body, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Txt(countdown(data.now, a.due), Type.mono(10.sp, if (hours < 24 * 60) Obs.Signal else Obs.Ink2))
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(c?.code ?: "", Type.mono(9.5.sp, ink), Modifier.width(62.dp))
            Txt("${a.due.date.relativeTo(data.today)} ${a.due.time.hhmm()}", Type.mono(9.5.sp, Obs.Ink3), Modifier.width(86.dp))
            EffortScale(a.loggedMinutes, a.estimateMinutes, ink, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Txt("${minutesText(a.loggedMinutes)}/${minutesText(a.estimateMinutes)}", Type.mono(9.5.sp, Obs.Ink3))
        }
    }
}

/** First launch: the steps that begin the record, in the order they fill the instruments. */
@Composable
private fun BeginColumn(data: SampleData, modifier: Modifier) {
    Column(modifier) {
        SectionRule("Begin observing")
        Spacer(Modifier.height(12.dp))
        Txt("Daybook plots what you enter. Start with your courses; the rest follows from them.", Type.BodyLight, maxLines = 3)
        Spacer(Modifier.height(18.dp))
        val steps = listOf(
            Triple("Add a course", "Code, name, instructor and weekly meetings. Classes appear on the dial and the week chart.", Mark.Event),
            Triple("Add assignments and exams", "Due dates and estimates. Deadlines appear on the scale with a countdown.", Mark.Deadline),
            Triple("Add a task", "Anything with or without a date. Due items collect in this column.", Mark.Task),
            Triple("Check the study limit", "The planner fills each day up to ${minutesText(data.dailyStudyLimitMinutes)} of study.", Mark.Study),
        )
        steps.forEachIndexed { i, (title, body, mark) ->
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Txt("${i + 1}".padStart(2, '0'), Type.mono(10.sp, Obs.Ink4), Modifier.width(26.dp).padding(top = 8.dp))
                Column(Modifier.weight(1f)) {
                    InstrumentButton(title, mark = { Glyph(mark, Obs.Ink2, size = 10.dp) }, emphasised = i == 0)
                    Spacer(Modifier.height(8.dp))
                    Txt(body, Type.mono(9.5.sp, Obs.Ink3), maxLines = 2)
                }
            }
        }
    }
}
