package app.daybook.prototypes.observatory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Assignment
import app.daybook.prototypes.Course
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.Meeting
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minutesText
import app.daybook.prototypes.relativeTo
import app.daybook.prototypes.shortName
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime

@Composable
fun CourseScreen(data: SampleData, initial: String) = ObservatoryShell(data, Nav.Courses) { compact ->
    var courseId by remember { mutableStateOf(initial) }
    val course = data.course(courseId) ?: return@ObservatoryShell
    val ink = Obs.ink(course)
    val side = if (compact) 320.dp else 384.dp
    Column(Modifier.fillMaxSize()) {
        CourseHeader(data, course, compact) { courseId = it }
        Spacer(Modifier.height(if (compact) 14.dp else 22.dp))
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val work = data.assignmentsOf(course.id)
                SectionRule("Coursework", figure = "${work.count { it.submitted }} submitted   ${work.count { !it.submitted }} open")
                Spacer(Modifier.height(4.dp))
                work.forEach { WorkRow(data, it, compact) }
                Spacer(Modifier.height(if (compact) 14.dp else 22.dp))
                val log = data.studyOf(course.id)
                SectionRule("Study logged per week", figure = "8 weeks   ${minutesText(log.sumOf { it.minutes })} total")
                Spacer(Modifier.height(6.dp))
                StudyChart(log, data.weekStart, ink, Modifier.weight(1f).fillMaxWidth())
            }
            Spacer(Modifier.width(if (compact) 22.dp else 36.dp))
            Column(Modifier.width(side).fillMaxHeight()) {
                Meetings(data, course, compact)
                Spacer(Modifier.height(if (compact) 14.dp else 20.dp))
                val open = data.tasksOf(course.id).filterNot { it.done }
                SectionRule("Open tasks", figure = "${open.size}")
                Spacer(Modifier.height(2.dp))
                open.forEach { t ->
                    Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Mark.Task, Obs.Ink2, size = 11.dp)
                        Spacer(Modifier.width(10.dp))
                        Txt(t.title, Type.Body, Modifier.weight(1f))
                        Spacer(Modifier.width(8.dp))
                        Txt(t.estimateMinutes?.let { minutesText(it) } ?: "", Type.mono(10.sp, Obs.Ink3))
                        Spacer(Modifier.width(10.dp))
                        Txt(t.due?.relativeTo(data.today) ?: "no date", Type.mono(10.sp, Obs.Ink2), Modifier.width(56.dp), align = TextAlign.End)
                    }
                }
                Spacer(Modifier.height(if (compact) 14.dp else 20.dp))
                val plan = data.plan.filter { it.courseId == course.id }.sortedWith(compareBy({ it.date.toEpochDays() }, { it.start.mod }))
                SectionRule("Study planned this week", figure = minutesText(plan.sumOf { it.end.mod - it.start.mod }))
                Spacer(Modifier.height(2.dp))
                plan.forEach { s ->
                    val past = LocalDateTime(s.date, s.end).absMinutes() <= data.now.absMinutes()
                    Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph(Mark.Study, if (past) ink.copy(alpha = 0.45f) else ink, size = 10.dp)
                        Spacer(Modifier.width(10.dp))
                        Txt(s.date.relativeTo(data.today), Type.mono(10.sp, if (past) Obs.Ink4 else Obs.Ink2), Modifier.width(72.dp))
                        Txt(span(s.start, s.end), Type.mono(10.sp, if (past) Obs.Ink4 else Obs.Ink3), Modifier.width(92.dp))
                        Txt(s.title, Type.Small, Modifier.weight(1f), color = if (past) Obs.Ink4 else Obs.Ink2)
                        Txt("${s.part}/${s.parts}", Type.mono(9.5.sp, Obs.Ink4))
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseHeader(data: SampleData, course: Course, compact: Boolean, onSwitch: (String) -> Unit) {
    val ink = Obs.ink(course)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).background(ink))
                Spacer(Modifier.width(8.dp))
                Txt(course.code, Type.mono(12.sp, ink, medium = true, tracking = 1.sp))
            }
            Spacer(Modifier.height(4.dp))
            Txt(course.name, if (compact) Type.Title else Type.Display)
            Spacer(Modifier.height(4.dp))
            val weekly = data.meetingsOf(course.id).sumOf { (it.end.mod - it.start.mod) * it.days.size }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt(course.instructor, Type.BodyLight.copy(color = Obs.Ink))
                Spacer(Modifier.width(16.dp))
                Txt("${minutesText(weekly)} of meetings a week", Type.mono(10.5.sp, Obs.Ink3))
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Legend("Courses this term", color = Obs.Ink4)
            Spacer(Modifier.height(6.dp))
            Row {
                data.courses.forEach { c ->
                    val active = c.id == course.id
                    val hover = rememberHover()
                    Column(
                        Modifier.width(if (compact) 104.dp else 128.dp).then(hover.modifier).clickable { onSwitch(c.id) }
                            .drawBehind {
                                if (active) drawRect(Obs.NavyLift)
                                drawRect(Obs.ink(c), Offset(0f, size.height - 2f), Size(size.width, 2f))
                            }
                            .reticle(active || hover.on, if (active) Obs.Ink else Obs.Ink4, 6.dp)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Txt(c.code, Type.mono(10.5.sp, if (active) Obs.Ink else Obs.Ink2, medium = active))
                        Txt(c.name, Type.Small.copy(fontSize = 11.5.sp), color = if (active) Obs.Ink2 else Obs.Ink3)
                    }
                    Spacer(Modifier.width(4.dp))
                }
            }
        }
    }
}

@Composable
private fun WorkRow(data: SampleData, a: Assignment, compact: Boolean) {
    val ink = Obs.ink(data.course(a.courseId))
    val hover = rememberHover()
    val late = !a.submitted && a.due.absMinutes() < data.now.absMinutes()
    Row(
        Modifier.fillMaxWidth().height(if (compact) 48.dp else 54.dp).then(hover.modifier)
            .drawBehind {
                if (hover.on) drawRect(Obs.NavyLift)
                drawLine(Obs.Grid, Offset(0f, size.height - 0.5f), Offset(size.width, size.height - 0.5f), 1f)
            }
            .reticle(hover.on, Obs.Ink2, 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(26.dp), contentAlignment = Alignment.Center) {
            Glyph(if (a.submitted) Mark.Done else if (a.isExam) Mark.Exam else Mark.Deadline, if (a.submitted) Obs.Ink3 else ink, size = 11.dp)
        }
        Column(Modifier.weight(1f)) {
            Txt(a.title, Type.Body, color = if (a.submitted) Obs.Ink2 else Obs.Ink)
            Txt(
                "${if (a.isExam) "Exam" else "Due"}  ${a.due.date.wdm()}  ${a.due.time.hhmm()}",
                Type.mono(9.5.sp, Obs.Ink3),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.width(if (compact) 170.dp else 250.dp)) {
            Row {
                Legend(if (a.isExam) "Revision" else "Logged", color = Obs.Ink4)
                Spacer(Modifier.weight(1f))
                Txt("${minutesText(a.loggedMinutes)} of ${minutesText(a.estimateMinutes)}", Type.mono(9.5.sp, Obs.Ink2))
            }
            Spacer(Modifier.height(4.dp))
            EffortScale(a.loggedMinutes, a.estimateMinutes, ink, Modifier.fillMaxWidth(), done = a.submitted)
        }
        Spacer(Modifier.width(16.dp))
        Box(Modifier.width(if (compact) 84.dp else 96.dp), contentAlignment = Alignment.CenterEnd) {
            when {
                a.submitted -> Legend("Submitted", color = Obs.Ink3)
                late -> Legend("Late", color = Obs.Signal)
                else -> Txt(countdown(data.now, a.due), Type.mono(10.5.sp, if (a.due.absMinutes() - data.now.absMinutes() < 7 * 1440) Obs.Signal else Obs.Ink2))
            }
        }
    }
}

@Composable
private fun Meetings(data: SampleData, course: Course, compact: Boolean) {
    val ink = Obs.ink(course)
    val meetings = data.meetingsOf(course.id)
    val next = data.events.filter { it.courseId == course.id && it.start != null && it.kind != EventKind.Exam && LocalDateTime(it.date, it.start!!).absMinutes() >= data.now.absMinutes() }
        .minByOrNull { LocalDateTime(it.date, it.start!!).absMinutes() }
    SectionRule("Weekly meetings")
    Spacer(Modifier.height(4.dp))
    meetings.forEach { m ->
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Glyph(Mark.Event, ink, size = 9.dp)
            Spacer(Modifier.width(10.dp))
            Txt(kindName(m.kind), Type.Small.copy(color = Obs.Ink), Modifier.width(if (compact) 76.dp else 90.dp))
            Txt(m.days.joinToString(" ") { it.shortName }, Type.mono(10.sp, Obs.Ink2), Modifier.width(64.dp))
            Txt(span(m.start, m.end), Type.mono(10.sp, Obs.Ink2), Modifier.width(88.dp))
            Txt(m.location, Type.mono(10.sp, Obs.Ink3), Modifier.weight(1f), align = TextAlign.End)
        }
    }
    Spacer(Modifier.height(8.dp))
    MeetingPattern(meetings, ink, data)
    if (next != null) {
        Spacer(Modifier.height(10.dp))
        val at = LocalDateTime(next.date, next.start!!)
        Row(
            Modifier.fillMaxWidth().drawBehind { drawRect(Obs.NavyDeep) }.reticle(true, Obs.Ink2, 6.dp).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Legend("Next meeting", color = Obs.Ink3)
                Spacer(Modifier.height(2.dp))
                Txt("${next.date.relativeTo(data.today)} ${span(next.start, next.end)}   ${next.location ?: ""}", Type.mono(11.sp, Obs.Ink))
            }
            Txt(countdown(data.now, at), Type.mono(12.sp, Obs.Signal, medium = true))
        }
    }
}

/** The weekly pattern: seven day columns over 08–20, each meeting as a block of ink. */
@Composable
private fun MeetingPattern(meetings: List<Meeting>, ink: androidx.compose.ui.graphics.Color, data: SampleData) {
    val measurer = rememberTextMeasurer()
    Canvas(Modifier.fillMaxWidth().height(78.dp)) {
        val left = 0f
        val w = size.width
        val cw = w / 7f
        val top = 14f
        val h = size.height - top - 2f
        fun y(min: Int) = top + (min - 8 * 60) / (12f * 60f) * h
        DayOfWeek.entries.forEachIndexed { i, d ->
            val x = left + i * cw
            val lab = measurer.measure(d.shortName.uppercase(), Type.mono(8.5.sp, if (data.today.dayOfWeek == d) Obs.Ink else Obs.Ink4))
            drawText(lab, topLeft = Offset(x + 3f, 0f))
            drawRect(Obs.Grid, Offset(x + 2f, top), Size(cw - 4f, h), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
            for (hr in listOf(10, 12, 14, 16, 18)) drawLine(Obs.Grid, Offset(x + 2f, y(hr * 60)), Offset(x + cw - 2f, y(hr * 60)), 1f)
            meetings.filter { d in it.days }.forEach { m ->
                val filled = m.kind == EventKind.Class
                val tl = Offset(x + 5f, y(m.start.mod)); val sz = Size(cw - 10f, y(m.end.mod) - y(m.start.mod))
                if (filled) drawRect(ink, tl, sz) else drawRect(ink, tl, sz, style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
            }
            if (data.today.dayOfWeek == d) {
                val ny = y(data.now.time.mod)
                drawLine(Obs.Signal, Offset(x + 2f, ny), Offset(x + cw - 2f, ny), 1.2f)
            }
        }
    }
}
