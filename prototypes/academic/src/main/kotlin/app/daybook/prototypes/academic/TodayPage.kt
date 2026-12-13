package app.daybook.prototypes.academic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Assignment
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.hhmm
import kotlinx.datetime.LocalTime

private enum class LineKind { Event, Study, Due }

private data class DayLine(
    val start: LocalTime,
    val end: LocalTime?,
    val title: String,
    val note: String,
    val kind: LineKind,
    val cloth: Color,
)

private fun dayLines(data: SampleData): List<DayLine> {
    val d = data.today
    val events = data.eventsOn(d).filter { it.start != null }.map { e ->
        val kindWord = when (e.kind) {
            EventKind.Class -> null
            EventKind.Lab -> "Lab"
            EventKind.Section -> "Discussion"
            EventKind.OfficeHours -> null
            EventKind.Appointment -> null
            EventKind.Exam -> "Examination"
        }
        DayLine(e.start!!, e.end, e.title, listOfNotNull(kindWord, e.location).joinToString(", "), LineKind.Event, Ac.cloth(data.course(e.courseId)?.colorIndex))
    }
    val study = data.planOn(d).map { s ->
        DayLine(s.start, s.end, s.title, "study, part ${s.part} of ${s.parts}", LineKind.Study, Ac.cloth(data.course(s.courseId)?.colorIndex))
    }
    val dueA = data.assignments.filter { it.due.date == d && !it.submitted }.map { a ->
        DayLine(a.due.time, null, a.title, "${data.course(a.courseId)?.code ?: ""} due", LineKind.Due, Ac.cloth(data.course(a.courseId)?.colorIndex))
    }
    val dueT = data.tasks.filter { it.due == d && it.dueTime != null && !it.done }.map { t ->
        DayLine(t.dueTime!!, null, t.title, "task due", LineKind.Due, Ac.cloth(data.course(t.courseId)?.colorIndex))
    }
    return (events + study + dueA + dueT).sortedWith(compareBy({ it.start }, { it.kind != LineKind.Due }))
}

@Composable
fun TodayPage(data: SampleData, onGo: (Dest) -> Unit) {
    val compact = LocalCompact.current
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(0.56f)) {
                Txt(data.today.longName(), T.display(compact))
                VSpace(if (compact) 6.dp else 8.dp)
                Txt(daySummary(data), T.lede(compact), Modifier.padding(end = 24.dp), maxLines = 2)
            }
            HSpace(if (compact) 36.dp else 56.dp)
            Colophon(data, Modifier.weight(0.44f).padding(top = 6.dp))
        }
        VSpace(if (compact) 20.dp else 30.dp)
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(0.56f).fillMaxHeight()) {
                SectionHead(1, "The order of the day", aside = { Txt("from ${dayLines(data).firstOrNull()?.start?.hhmm() ?: "08:00"}", T.meta(compact)) })
                DayOrder(data, Modifier.fillMaxWidth().weight(1f))
            }
            HSpace(if (compact) 36.dp else 56.dp)
            Column(Modifier.weight(0.44f).fillMaxHeight()) {
                DueToday(data)
                VSpace(if (compact) 18.dp else 28.dp)
                DeadlinesAhead(data, if (compact) 4 else 6, onMore = { onGo(Dest.Tasks) })
            }
        }
    }
}

private fun daySummary(data: SampleData): String {
    val ev = data.eventsOn(data.today)
    val classes = ev.count { it.kind in setOf(EventKind.Class, EventKind.Lab, EventKind.Section) }
    val oh = ev.count { it.kind == EventKind.OfficeHours }
    val other = ev.count { it.kind == EventKind.Appointment || it.kind == EventKind.Exam }
    val study = data.planOn(data.today).size
    val parts = listOfNotNull(
        if (classes > 0) plural(classes, "class", "classes") else null,
        if (oh > 0) plural(oh, "office hour") else null,
        if (other > 0) plural(other, "appointment") else null,
        if (study > 0) plural(study, "planned study session") else null,
    )
    val due = data.assignments.filter { it.due.date == data.today && !it.submitted }
    val overdue = data.tasks.count { data.overdue(it) }
    val sb = StringBuilder()
    sb.append(joinProse(parts).replaceFirstChar { it.uppercase() }).append(".")
    due.firstOrNull()?.let { sb.append(" ${it.title.substringBefore(":")} is due at ${it.due.time.hhmm()}.") }
    if (overdue > 0) sb.append(" ${Word(overdue)} task ${if (overdue == 1) "is" else "are"} overdue.")
    return sb.toString()
}

/** Figures that matter today, set like a colophon: the term, today's study, the week's log. */
@Composable
fun Colophon(data: SampleData, modifier: Modifier = Modifier) {
    val compact = LocalCompact.current
    val planned = data.planOn(data.today).sumOf { minutesBetween(it.start, it.end) }
    val logged = data.studyLog.filter { it.weekStart == data.weekStart }.sumOf { it.minutes }
    val rowH = if (compact) 25.dp else 28.dp
    Column(modifier) {
        ColophonRow("Term", "week ${data.termWeek} of ${data.termWeeks}", rowH) {
            TermTicks(data.termWeek, data.termWeeks, Modifier.fillMaxWidth().height(12.dp))
        }
        ColophonRow("Study planned today", if (planned > 0) "${dur(planned)} of ${dur(data.dailyStudyLimitMinutes)}" else "none", rowH) {
            Measure(planned / data.dailyStudyLimitMinutes.toFloat(), Ac.GreenText, Modifier.fillMaxWidth())
        }
        ColophonRow("Logged this week", if (logged > 0) dur(logged) else "nothing yet", rowH, null)
    }
}

@Composable
private fun ColophonRow(label: String, figure: String, h: androidx.compose.ui.unit.Dp, graphic: (@Composable () -> Unit)?) {
    val compact = LocalCompact.current
    Row(Modifier.fillMaxWidth().height(h), verticalAlignment = Alignment.CenterVertically) {
        Txt(label, T.meta(compact), Modifier.weight(1f))
        Box(Modifier.width(if (compact) 96.dp else 130.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) { graphic?.invoke() }
        Txt(figure, T.figure(compact).c(Ac.Ink).copy(textAlign = TextAlign.End), Modifier.width(if (compact) 104.dp else 118.dp))
    }
}

@Composable
fun TermTicks(week: Int, weeks: Int, modifier: Modifier) {
    Canvas(modifier) {
        val step = size.width / (weeks - 1).coerceAtLeast(1)
        for (i in 0 until weeks) {
            val x = (i * step).coerceIn(1f, size.width - 1f)
            val n = i + 1
            val c = when {
                n == week -> Ac.Burgundy
                n < week -> Ac.Ink2
                else -> Ac.RuleStrong
            }
            val top = if (n == week) 0f else size.height * 0.3f
            drawLine(c, Offset(x, top), Offset(x, size.height), if (n == week) 2.dp.toPx() else 1.2.dp.toPx())
        }
    }
}

@Composable
private fun DayOrder(data: SampleData, modifier: Modifier) = androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
    val n = dayLines(data).size + 1
    val fit = (maxHeight - 8.dp) / n - 1.dp
    DayOrderRows(data, fit.coerceIn(30.dp, if (LocalCompact.current) 36.dp else 44.dp))
}

@Composable
private fun DayOrderRows(data: SampleData, rowH: androidx.compose.ui.unit.Dp) {
    val compact = LocalCompact.current
    val lines = dayLines(data)
    val now = data.now.time
    val timeW = if (compact) 92.dp else 104.dp
    val nextUp = lines.firstOrNull { it.kind == LineKind.Event && it.start > now }
    var hoverIndex by remember { mutableStateOf(-1) }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        var nowDrawn = false
        lines.forEachIndexed { i, l ->
            if (!nowDrawn && l.start > now) {
                nowDrawn = true
                Row(Modifier.fillMaxWidth().height(rowH), verticalAlignment = Alignment.CenterVertically) {
                    Txt(now.hhmm(), T.figure(compact).c(Ac.Burgundy), Modifier.width(timeW))
                    val lead = nextUp?.let { "Now. ${it.title} in ${minutesBetween(now, it.start)} minutes" } ?: "Now"
                    Txt(lead, T.meta(compact).c(Ac.Burgundy))
                    HSpace(12.dp)
                    Box(Modifier.weight(1f).height(1.5.dp).background(Ac.Burgundy))
                }
            }
            val past = (l.end ?: l.start) <= now
            val ink = if (past) Ac.Ink3 else Ac.Ink
            val (src, hovered) = rememberHover()
            Row(
                Modifier.fillMaxWidth().height(rowH).press(src) { hoverIndex = i },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val timeText = if (l.end != null) span(l.start, l.end) else l.start.hhmm()
                Txt(timeText, T.figure(compact).c(if (past) Ac.Ink3 else Ac.Ink2), Modifier.width(timeW))
                Box(Modifier.width(18.dp).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                    when (l.kind) {
                        LineKind.Due -> Txt("†", T.body(compact).c(if (past) Ac.Ink3 else Ac.GreenText))
                        LineKind.Study -> ClothMark(if (past) l.cloth.copy(alpha = 0.45f) else l.cloth, Modifier.height(rowH - 12.dp), hollow = true)
                        LineKind.Event -> ClothMark(if (past) l.cloth.copy(alpha = 0.45f) else l.cloth, Modifier.height(rowH - 12.dp))
                    }
                }
                val ts = T.body(compact).c(ink).copy(fontStyle = if (l.kind == LineKind.Study || hovered) FontStyle.Italic else FontStyle.Normal)
                Txt(l.title, ts, Modifier.weight(1f))
                HSpace(12.dp)
                Txt(l.note, T.meta(compact).c(if (past) Ac.Ink3 else Ac.Ink2).copy(textAlign = TextAlign.End), Modifier.width(if (compact) 150.dp else 190.dp))
            }
            HRule(if (hovered) Ac.Ink2 else Ac.Rule)
        }
    }
}

@Composable
private fun DueToday(data: SampleData) {
    val compact = LocalCompact.current
    val overdue = data.tasks.filter { data.overdue(it) }
    val today = data.tasks.filter { it.due == data.today }.sortedWith(compareBy({ it.done }, { it.dueTime ?: LocalTime(23, 59) }, { -it.priority.ordinal }))
    val list = overdue + today
    val open = list.count { !it.done }
    SectionHead(2, "Due today", aside = { Txt("${word(open)} open", T.meta(compact)) })
    Column(Modifier.padding(top = 4.dp)) {
        list.forEach { t -> TaskLine(data, t) }
    }
}

@Composable
private fun TaskLine(data: SampleData, t: Task) {
    val compact = LocalCompact.current
    var done by remember(t.id) { mutableStateOf(t.done) }
    val overdue = data.overdue(t) && !done
    val (src, hovered) = rememberHover()
    Column(Modifier.fillMaxWidth().press(src) { done = !done }) {
        Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 5.dp else 7.dp), verticalAlignment = Alignment.Top) {
            TickBox(done, overdue, Modifier.padding(top = if (compact) 5.dp else 6.dp))
            HSpace(14.dp)
            Column(Modifier.weight(1f)) {
                val style = T.body(compact).c(if (done) Ac.Ink3 else Ac.Ink).copy(fontStyle = if (hovered) FontStyle.Italic else FontStyle.Normal)
                if (done) Txt(struck(t.title), style) else Txt(t.title, style)
                Txt(taskMeta(data, t, done), T.meta(compact).c(if (overdue) Ac.Burgundy else if (done) Ac.Ink3 else Ac.Ink2).copy(fontSize = if (compact) 13.5.sp else 14.5.sp))
            }
        }
    }
}

fun taskMeta(data: SampleData, t: Task, done: Boolean = t.done): String {
    if (done) return "done"
    val parts = mutableListOf<String>()
    if (data.overdue(t)) parts += "overdue since ${t.due!!.longName()}"
    data.course(t.courseId)?.let { parts += it.code }
    t.dueTime?.let { parts += "by ${it.hhmm()}" }
    if (t.subtasksTotal > 0) parts += "${t.subtasksDone} of ${t.subtasksTotal} subtasks"
    t.estimateMinutes?.let { parts += "about ${dur(it)}" }
    if (t.recurring) parts += "recurring"
    when (t.priority) {
        app.daybook.prototypes.Priority.High -> parts += "high priority"
        app.daybook.prototypes.Priority.Medium -> parts += "medium priority"
        app.daybook.prototypes.Priority.Low -> parts += "low priority"
        else -> Unit
    }
    if (parts.isEmpty()) parts += "no further detail"
    return parts.joinToString(", ")
}

@Composable
private fun DeadlinesAhead(data: SampleData, max: Int, onMore: () -> Unit) {
    val compact = LocalCompact.current
    val upcoming = data.assignments.filter { !it.submitted && it.due >= data.now }.sortedBy { it.due }
    SectionHead(3, "Deadlines ahead", aside = { TextAction("all ${upcoming.size}", style = T.meta(compact), onClick = onMore) })
    Column(Modifier.padding(top = 2.dp)) {
        upcoming.take(max).forEach { a -> DeadlineLine(data, a) }
        VSpace(6.dp)
        Txt("† assignment    ‡ examination", T.small(compact).italic())
    }
}

@Composable
private fun DeadlineLine(data: SampleData, a: Assignment) {
    val compact = LocalCompact.current
    val c = data.course(a.courseId)
    val (src, hovered) = rememberHover()
    Row(Modifier.fillMaxWidth().height(if (compact) 29.dp else 33.dp).press(src) {}, verticalAlignment = Alignment.CenterVertically) {
        Txt(a.due.date.mediumName(), T.figure(compact).c(Ac.Ink), Modifier.width(if (compact) 84.dp else 92.dp))
        Txt(a.due.time.hhmm(), T.figure(compact), Modifier.width(if (compact) 48.dp else 54.dp))
        Txt(if (a.isExam) "‡" else "†", T.body(compact).c(Ac.GreenText), Modifier.width(16.dp))
        Txt(a.title, T.body(compact).copy(fontStyle = if (hovered) FontStyle.Italic else FontStyle.Normal), Modifier.weight(1f))
        HSpace(10.dp)
        Box(Modifier.width(6.dp).height(12.dp).background(Ac.cloth(c?.colorIndex)))
        HSpace(6.dp)
        Txt(c?.code ?: "", T.small(compact).c(Ac.Ink2), Modifier.width(if (compact) 70.dp else 72.dp))
    }
    HRule(if (hovered) Ac.Ink2 else Ac.Rule)
}

