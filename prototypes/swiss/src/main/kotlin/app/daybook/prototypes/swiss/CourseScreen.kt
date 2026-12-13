package app.daybook.prototypes.swiss

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.Meeting
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.plusDays
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/* Course: a line on the network. The register of courses on top, then the course's data sheet. */

private fun SampleData.nextMeeting(courseId: String): Pair<Meeting, LocalDate>? {
    for (i in 0..7) {
        val d = today.plusDays(i)
        val m = meetingsOf(courseId).filter { d.dayOfWeek in it.days && LocalDateTime(d, it.end) > now }.minByOrNull { it.start }
        if (m != null) return m to d
    }
    return null
}

private fun EventKind.label() = when (this) {
    EventKind.Class -> "Class"; EventKind.Lab -> "Lab"; EventKind.Section -> "Discussion section"
    EventKind.OfficeHours -> "Office hours"; EventKind.Appointment -> "Appointment"; EventKind.Exam -> "Exam"
}

@Composable
fun CourseScreen(data: SampleData, courseId: String, onCourse: (String) -> Unit) {
    val g = LocalGrid.current
    val course = data.course(courseId) ?: return
    val gap = if (g.wide) 24.dp else 16.dp
    Column(Modifier.fillMaxSize().padding(top = if (g.wide) 20.dp else 14.dp)) {
        // Course register: one tab per course, three columns each.
        Box(Modifier.fillMaxWidth().height(if (g.wide) 56.dp else 50.dp)) {
            data.courses.forEachIndexed { i, c -> CourseTab(data, i, c.id, c.id == courseId, Modifier.cols(g, i * 3, 3).fillMaxHeight()) { onCourse(c.id) } }
        }
        Rule(3.dp, modifier = Modifier.padding(horizontal = g.margin))
        Spacer(Modifier.height(gap))
        // Hero band.
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.cols(g, 0, 6)) {
                T(course.code, Ty.fig(if (g.wide) 104 else 80))
                Spacer(Modifier.height(if (g.wide) 16.dp else 12.dp))
                T(course.name, Ty.s(if (g.wide) 28 else 23, FontWeight.SemiBold, track = -0.4f, line = 1.1f))
                Spacer(Modifier.height(4.dp))
                T(course.instructor, Ty.BodyM, color = Sw.Grey1)
            }
            NextMeeting(data, course.id, Modifier.cols(g, 6, 3))
            Meetings(data, course.id, Modifier.cols(g, 9, 3))
        }
        Spacer(Modifier.height(gap + 4.dp))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.cols(g, 0, 7)) {
                Coursework(data, course.id)
                Spacer(Modifier.height(gap))
                OpenTasks(data, course.id)
            }
            Column(Modifier.cols(g, 7, 5)) {
                StudyChart(data, course.id)
                Spacer(Modifier.height(gap))
                ThisWeek(data, course.id)
            }
        }
    }
}

@Composable
private fun CourseTab(data: SampleData, index: Int, id: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = data.course(id)!!
    val fg = if (on) Sw.Paper else Sw.Ink
    val sub = if (on) Sw.Paper else Sw.Grey1
    val open = data.tasksOf(id).count { !it.done }
    Row(
        modifier.then(if (on) Modifier.background(Sw.Ink) else Modifier.hoverFill(onClick = onClick)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        T((index + 1).toString().padStart(2, '0'), Ty.s(11, FontWeight.Medium, tnum = true), Modifier.width(26.dp).align(Alignment.Top), sub)
        Column(Modifier.weight(1f)) {
            T(c.code, Ty.s(16, FontWeight.ExtraBold, track = -0.2f), color = fg)
            T(c.name, Ty.Small, color = sub)
        }
        Column(horizontalAlignment = Alignment.End) {
            T(open.toString(), Ty.fig(20), color = fg)
            T("open", Ty.Label, color = sub)
        }
    }
}

@Composable
private fun NextMeeting(data: SampleData, courseId: String, modifier: Modifier) {
    val g = LocalGrid.current
    val nm = data.nextMeeting(courseId)
    Column(modifier) {
        SectionHead("Next meeting")
        if (nm == null) { T("None this week", Ty.Body, color = Sw.Grey1); return@Column }
        val (m, d) = nm
        val start = LocalDateTime(d, m.start)
        Spacer(Modifier.height(4.dp))
        T(m.start.hhmm(), Ty.fig(if (g.wide) 56 else 46))
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            T(d.relativeLabel(data.today), Ty.BodyB)
            Spacer(Modifier.width(8.dp))
            val mins = minutesBetween(data.now, start)
            if (mins > 0) SignalTag("in ${untilText(mins)}") else SignalTag("Now")
        }
        T("${m.kind.label()} · ${m.location} · until ${m.end.hhmm()}", Ty.Small, color = Sw.Grey1, maxLines = 2)
    }
}

private fun LocalDate.relativeLabel(today: LocalDate): String =
    if (this == today) "Today" else if (this == today.plusDays(1)) "Tomorrow" else short()

@Composable
private fun Meetings(data: SampleData, courseId: String, modifier: Modifier) {
    Column(modifier) {
        SectionHead("Weekly meetings", right = data.meetingsOf(courseId).sumOf { it.days.size }.toString() + " per week")
        for (m in data.meetingsOf(courseId)) {
            Rule(1.dp, Sw.Rule)
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    T(m.days.joinToString(" ") { it.shortName }, Ty.BodyB)
                    T("${m.kind.label()} · ${m.location}", Ty.Small, color = Sw.Grey1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    T(m.start.hhmm(), Ty.s(15, FontWeight.SemiBold, tnum = true))
                    T(m.end.hhmm(), Ty.TimeS, color = Sw.Grey1)
                }
            }
        }
        Rule(1.dp, Sw.Rule)
    }
}

@Composable
private fun Coursework(data: SampleData, courseId: String) {
    val g = LocalGrid.current
    val items = data.assignmentsOf(courseId)
    val rowH = if (g.wide) 72.dp else 52.dp
    val daysW = if (g.wide) 64.dp else 56.dp
    val loggedW = if (g.wide) 112.dp else 100.dp
    val meterW = if (g.wide) 120.dp else 84.dp
    Column(Modifier.fillMaxWidth()) {
        SectionHead("Coursework", right = "${items.count { it.submitted }} of ${items.size} submitted")
        Row(Modifier.fillMaxWidth().height(22.dp), verticalAlignment = Alignment.CenterVertically) {
            T("Days", Ty.Label, Modifier.width(daysW), Sw.Grey1)
            T("Assignment or exam", Ty.Label, Modifier.weight(1f), Sw.Grey1)
            T("Logged / estimate", Ty.Label, Modifier.width(loggedW), Sw.Grey1, align = TextAlign.End)
            Spacer(Modifier.width(16.dp))
            T("Progress", Ty.Label, Modifier.width(meterW), Sw.Grey1)
        }
        for (a in items) {
            val days = data.daysUntil(a.due.date)
            val ink = if (a.submitted) Sw.Grey1 else Sw.Ink
            Column(Modifier.fillMaxWidth().hoverFill(onClick = {})) {
                Rule(1.dp, Sw.Rule)
                Row(Modifier.fillMaxWidth().height(rowH - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(daysW)) {
                        if (a.submitted) Glyph(GlyphKind.Check, Sw.Grey1, 16.dp)
                        else Row(verticalAlignment = Alignment.Bottom) {
                            T(days.toString(), Ty.fig(if (g.wide) 30 else 26))
                            T(" d", Ty.SmallM, color = Sw.Grey1)
                        }
                    }
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (a.isExam) { InkTag("Exam"); Spacer(Modifier.width(6.dp)) }
                            T(a.title, Ty.BodyB, color = ink)
                        }
                        val state = if (a.submitted) "Submitted · was due ${a.due.date.short()}" else "Due ${a.due.date.short()}, ${a.due.time.hhmm()}"
                        T(state, Ty.Small, color = Sw.Grey1)
                    }
                    Row(Modifier.width(loggedW), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.Bottom) {
                        T(hm(a.loggedMinutes), Ty.s(15, FontWeight.SemiBold, tnum = true), color = ink)
                        T(" / ${hm(a.estimateMinutes)}", Ty.s(12, FontWeight.Medium, tnum = true), color = Sw.Grey1)
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.width(meterW)) {
                        Meter(a.loggedMinutes, a.estimateMinutes, Modifier.fillMaxWidth(), done = a.submitted)
                        Spacer(Modifier.height(4.dp))
                        T("${a.loggedMinutes * 100 / a.estimateMinutes} %", Ty.s(11, FontWeight.Medium, tnum = true), color = Sw.Grey1)
                    }
                }
            }
        }
        Rule(1.dp)
    }
}

@Composable
private fun OpenTasks(data: SampleData, courseId: String) {
    val g = LocalGrid.current
    val items = data.tasksOf(courseId).filter { !it.done }.sortedBy { it.due }
    val rowH = if (g.wide) 46.dp else 31.dp
    Column(Modifier.fillMaxWidth()) {
        SectionHead("Open tasks", right = items.size.toString())
        for (t in items) {
            Column(Modifier.fillMaxWidth().hoverFill(onClick = {})) {
                Rule(1.dp, Sw.Rule)
                Row(Modifier.fillMaxWidth().height(rowH - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    CheckSquare(false, size = 12.dp)
                    Spacer(Modifier.width(12.dp))
                    T(t.title, Ty.BodyM, Modifier.weight(1f).padding(end = 12.dp))
                    if (t.subtasksTotal > 0) {
                        SubtaskSquares(t.subtasksDone, t.subtasksTotal, cell = 6.dp)
                        Spacer(Modifier.width(16.dp))
                    }
                    PriorityBars(t.priority)
                    Spacer(Modifier.width(16.dp))
                    T(t.estimateMinutes?.let { hm(it) } ?: "—", Ty.Num, Modifier.width(44.dp), align = TextAlign.End)
                    T(t.due?.short() ?: "No date", Ty.s(12, FontWeight.Medium, tnum = true), Modifier.width(96.dp), align = TextAlign.End)
                }
            }
        }
        Rule(1.dp)
    }
}

/** Eight weeks of logged study: plain bars, values printed, the current (incomplete) week on the signal field. */
@Composable
private fun StudyChart(data: SampleData, courseId: String) {
    val g = LocalGrid.current
    val weeks = data.studyOf(courseId)
    val total = weeks.sumOf { it.minutes }
    val max = (weeks.maxOfOrNull { it.minutes } ?: 1).coerceAtLeast(1)
    val chartH = if (g.wide) 146.dp else 112.dp
    Column(Modifier.fillMaxWidth()) {
        SectionHead("Study logged, last ${weeks.size} weeks")
        Row(verticalAlignment = Alignment.Bottom) {
            T(dur(total), Ty.fig(if (g.wide) 34 else 28))
            Spacer(Modifier.width(10.dp))
            T("total · ${dur(total / weeks.size.coerceAtLeast(1))} a week on average", Ty.Small, color = Sw.Grey1)
        }
        Spacer(Modifier.height(if (g.wide) 14.dp else 10.dp))
        Row(Modifier.fillMaxWidth().height(chartH), horizontalArrangement = Arrangement.spacedBy(if (g.wide) 10.dp else 8.dp), verticalAlignment = Alignment.Bottom) {
            weeks.forEachIndexed { i, w ->
                val current = w.weekStart == data.weekStart
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight()) {
                    val barMax = maxHeight - 18.dp
                    val h = barMax * (w.minutes.toFloat() / max)
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                        T(hm(w.minutes), Ty.s(11, FontWeight.SemiBold, tnum = true), Modifier.padding(bottom = 3.dp))
                        Box(Modifier.fillMaxWidth().height(h).then(if (current) Modifier.background(Sw.Signal).border(1.dp, Sw.Ink) else Modifier.background(Sw.Ink)))
                    }
                }
            }
        }
        Rule(1.dp)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(if (g.wide) 10.dp else 8.dp)) {
            weeks.forEachIndexed { i, w ->
                val tw = data.termWeek - (weeks.size - 1 - i)
                val current = w.weekStart == data.weekStart
                Column(Modifier.weight(1f)) {
                    T("W$tw", Ty.s(11, if (current) FontWeight.ExtraBold else FontWeight.Medium, tnum = true))
                    T(if (current) "so far" else "${w.weekStart.day} ${w.weekStart.month.shortName}", Ty.s(10, tnum = true), color = Sw.Grey1)
                }
            }
        }
    }
}

/** The course's week: meetings and planned study, in order. */
@Composable
private fun ThisWeek(data: SampleData, courseId: String) {
    val g = LocalGrid.current
    data class Item(val date: LocalDate, val start: kotlinx.datetime.LocalTime, val text: String, val study: Boolean)
    val items = (data.events.filter { it.courseId == courseId && it.start != null }.map { Item(it.date, it.start!!, "${it.kind.label()} · ${it.location}", false) } +
        data.plan.filter { it.courseId == courseId }.map { Item(it.date, it.start, "Study · ${it.title.substringBefore(':')} ${it.part}/${it.parts}", true) })
        .filter { LocalDateTime(it.date, it.start) >= LocalDateTime(data.today, kotlinx.datetime.LocalTime(0, 0)) }
        .sortedWith(compareBy({ it.date }, { it.start }))
    val rowH = if (g.wide) 27.dp else 24.dp
    Column(Modifier.fillMaxWidth()) {
        SectionHead("Rest of this week", right = "${items.size}")
        for (it in items) {
            val past = LocalDateTime(it.date, it.start) < data.now
            val ink = if (past) Sw.Grey2 else Sw.Ink
            Column(Modifier.fillMaxWidth()) {
                Rule(1.dp, Sw.Rule)
                Row(Modifier.fillMaxWidth().height(rowH - 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    T(it.date.relativeLabel(data.today).let { s -> if (s.length > 9) "${it.date.dayOfWeek.shortName} ${it.date.day}" else s }, Ty.s(12, FontWeight.SemiBold), Modifier.width(if (g.wide) 78.dp else 66.dp), ink)
                    T(it.start.hhmm(), Ty.s(12, FontWeight.Medium, tnum = true), Modifier.width(46.dp), ink)
                    Box(Modifier.width(18.dp)) { Glyph(if (it.study) GlyphKind.SquareDash else GlyphKind.SquareFill, ink, 8.dp) }
                    T(it.text, Ty.Small, Modifier.weight(1f), if (past) Sw.Grey2 else Sw.Grey1)
                }
            }
        }
    }
}

